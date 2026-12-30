package com.flashticket.inventory;

import com.flashticket.common.SeatUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * The flash-sale concurrency guard. Thousands of concurrent "Buy Now" clicks
 * hit this layer first; only requests that clear the Redis gate ever reach
 * the database. Two strategies are provided:
 *
 *  - reserveSeatCount(): atomic DECRBY against a per-show counter, for
 *    "any seat in this tier" purchases (fast path, no lock contention).
 *  - reserveSpecificSeat(): a short-lived Redisson lock for seat-level
 *    selection (e.g. "row A seat 12"), where two users must never win the
 *    same specific seat.
 */
@Slf4j
@Service
public class InventoryService {

    private static final String AVAILABLE_COUNT_KEY_PREFIX = "show:available-count:";
    private static final String SEAT_LOCK_KEY_PREFIX = "show:seat-lock:";
    private static final String RESERVATION_KEY_PREFIX = "show:reservation:";

    private final StringRedisTemplate redisTemplate;
    private final RedissonClient redissonClient;
    private final EventShowRepository eventShowRepository;
    private final com.flashticket.order.OrderRepository orderRepository;

    @Value("${flashticket.redis.reservation-ttl-seconds:600}")
    private long reservationTtlSeconds;

    @Value("${flashticket.redis.kafka.enabled:false}")
    private boolean redisKafkaEnabled;

    public InventoryService(
            StringRedisTemplate redisTemplate,
            RedissonClient redissonClient,
            EventShowRepository eventShowRepository,
            com.flashticket.order.OrderRepository orderRepository) {
        this.redisTemplate = redisTemplate;
        this.redissonClient = redissonClient;
        this.eventShowRepository = eventShowRepository;
        this.orderRepository = orderRepository;
    }

    /** Called once when a show goes on sale, to seed the Redis counter from the DB. */
    public void seedAvailability(UUID showId, int availableSeats) {
        if (!redisKafkaEnabled) {
            return;
        }
        // Plain numeric string — DECRBY/INCRBY need this to NOT be JSON-encoded.
        redisTemplate.opsForValue().set(AVAILABLE_COUNT_KEY_PREFIX + showId, String.valueOf(availableSeats));
    }

    /** Seeds Redis only when absent so concurrent cold-start requests cannot overwrite decrements. */
    private void ensureCounterSeeded(EventShow show) {
        String countKey = AVAILABLE_COUNT_KEY_PREFIX + show.getId();
        Boolean seeded = redisTemplate.opsForValue().setIfAbsent(countKey, String.valueOf(show.getAvailableSeats()));
        if (Boolean.TRUE.equals(seeded)) {
            log.info("Auto-seeded Redis availability for show '{}' with {} seats", show.getTitle(), show.getAvailableSeats());
        }
    }

    /** Removes the cached Redis counter when a show is deleted. */
    public void removeAvailability(UUID showId) {
        if (!redisKafkaEnabled) {
            return;
        }
        try {
            redisTemplate.delete(AVAILABLE_COUNT_KEY_PREFIX + showId);
        } catch (Exception e) {
            log.warn("Failed to remove Redis availability key for deleted show {}: {}", showId, e.getMessage());
        }
    }

    /**
     * Fast-path reservation: atomically decrements the show's available-seat
     * counter in Redis when enabled, or atomically in MongoDB otherwise.
     */
    public String reserveSeatCount(UUID showId, UUID userId, int seatQuantity) {
        int qty = Math.max(1, seatQuantity);
        if (!redisKafkaEnabled) {
            if (!eventShowRepository.existsById(showId)) {
                throw new IllegalArgumentException("Show not found: " + showId);
            }
            if (!eventShowRepository.decrementAvailableSeats(showId, qty)) {
                throw new SeatUnavailableException("Sold out: not enough seats remaining for show " + showId);
            }
            String reservationId = "mongo-" + UUID.randomUUID();
            log.info("Reserved {} seats directly in MongoDB for show={} user={} reservationId={}",
                    qty, showId, userId, reservationId);
            return reservationId;
        }
        String countKey = AVAILABLE_COUNT_KEY_PREFIX + showId;

        // Auto-seed Redis from DB if key is missing (atomic SETNX prevents overwriting concurrent decrements)
        if (Boolean.FALSE.equals(redisTemplate.hasKey(countKey))) {
            EventShow show = eventShowRepository.findById(showId)
                    .orElseThrow(() -> new IllegalArgumentException("Show not found: " + showId));
            ensureCounterSeeded(show);
        }

        Long remaining = redisTemplate.opsForValue().decrement(countKey, qty);

        if (remaining == null) {
            throw new IllegalStateException("Unable to reserve seats in Redis for show " + showId);
        }
        if (remaining < 0) {
            // Restore the counter — we shouldn't have gone below zero.
            redisTemplate.opsForValue().increment(countKey, qty);
            throw new SeatUnavailableException("Sold out: not enough seats remaining for show " + showId);
        }

        String reservationId = UUID.randomUUID().toString();
        String reservationKey = RESERVATION_KEY_PREFIX + reservationId;
        try {
            redisTemplate.opsForHash().put(reservationKey, "showId", showId.toString());
            redisTemplate.opsForHash().put(reservationKey, "userId", userId.toString());
            redisTemplate.opsForHash().put(reservationKey, "seatQuantity", String.valueOf(qty));
            redisTemplate.expire(reservationKey, Duration.ofSeconds(reservationTtlSeconds));
        } catch (RuntimeException e) {
            redisTemplate.delete(reservationKey);
            redisTemplate.opsForValue().increment(countKey, qty);
            throw e;
        }

        log.info("Soft-reserved {} seats for show={} user={} reservationId={} remaining={}",
                qty, showId, userId, reservationId, remaining);
        return reservationId;
    }

    public String reserveSeatCount(UUID showId, UUID userId) {
        return reserveSeatCount(showId, userId, 1);
    }

    /**
     * Reserves multiple specific seats chosen from the interactive seat matrix.
     * Uses Redisson distributed locks when Redis/Kafka is enabled, or atomic
     * MongoDB inventory decrements with active-order checks otherwise.
     */
    public String reserveSeats(UUID showId, List<String> seatCodes, UUID userId) {
        if (seatCodes == null || seatCodes.isEmpty()) {
            return reserveSeatCount(showId, userId, 1);
        }

        List<String> normalizedSeatCodes = seatCodes.stream()
                .filter(code -> code != null && !code.isBlank())
                .map(code -> code.trim().toUpperCase())
                .distinct()
                .sorted()
                .toList();
        if (normalizedSeatCodes.size() != seatCodes.size()) {
            throw new SeatUnavailableException("Seat selections must be non-empty and unique");
        }

        EventShow show = eventShowRepository.findById(showId)
                .orElseThrow(() -> new IllegalArgumentException("Show not found: " + showId));

        Set<String> validSeatCodes = buildValidSeatCodes(show.getTotalSeats() > 0 ? show.getTotalSeats() : 50);
        for (String seatCode : normalizedSeatCodes) {
            if (!validSeatCodes.contains(seatCode)) {
                throw new IllegalArgumentException("Invalid seat code for this show: " + seatCode);
            }
        }

        Set<String> bookedSeatCodes = findBookedSeatCodes(showId);
        for (String seatCode : normalizedSeatCodes) {
            if (bookedSeatCodes.contains(seatCode)) {
                throw new SeatUnavailableException("Seat " + seatCode + " is already reserved or booked");
            }
        }

        if (!redisKafkaEnabled) {
            if (!eventShowRepository.decrementAvailableSeats(showId, normalizedSeatCodes.size())) {
                throw new SeatUnavailableException("Sold out: not enough seats remaining for show " + showId);
            }
            String reservationId = "mongo-" + UUID.randomUUID();
            log.info("Reserved seats {} directly in MongoDB for show={} user={} reservationId={}",
                    String.join(",", normalizedSeatCodes), showId, userId, reservationId);
            return reservationId;
        }

        String countKey = AVAILABLE_COUNT_KEY_PREFIX + showId;
        if (Boolean.FALSE.equals(redisTemplate.hasKey(countKey))) {
            ensureCounterSeeded(show);
        }

        List<RLock> acquiredLocks = new ArrayList<>();
        try {
            // Acquire locks in sorted canonical order to prevent deadlocks across overlapping requests
            for (String seatCode : normalizedSeatCodes) {
                String lockKey = SEAT_LOCK_KEY_PREFIX + showId + ":" + seatCode;
                RLock lock = redissonClient.getLock(lockKey);
                boolean acquired = lock.tryLock(400, TimeUnit.MILLISECONDS);
                if (!acquired) {
                    throw new SeatUnavailableException("Seat " + seatCode + " is currently being selected by another customer");
                }
                acquiredLocks.add(lock);
            }

            // Re-verify none of the seats are already taken in Redis or DB while holding locks
            Set<String> latestBookedSeats = findBookedSeatCodes(showId);
            for (String seatCode : normalizedSeatCodes) {
                if (latestBookedSeats.contains(seatCode)) {
                    throw new SeatUnavailableException("Seat " + seatCode + " is already reserved or booked");
                }
                String seatStateKey = "show:seat-state:" + showId + ":" + seatCode;
                if (Boolean.TRUE.equals(redisTemplate.hasKey(seatStateKey))) {
                    throw new SeatUnavailableException("Seat " + seatCode + " is already reserved or booked");
                }
            }

            // Atomically decrement the available count
            Long remaining = redisTemplate.opsForValue().decrement(countKey, normalizedSeatCodes.size());
            if (remaining == null) {
                throw new IllegalStateException("Unable to reserve seats in Redis for show " + showId);
            }
            if (remaining < 0) {
                redisTemplate.opsForValue().increment(countKey, normalizedSeatCodes.size());
                throw new SeatUnavailableException("Sold out: not enough seats remaining for show " + showId);
            }

            String reservationId = UUID.randomUUID().toString();
            String reservationKey = RESERVATION_KEY_PREFIX + reservationId;
            String joinedCodes = String.join(",", normalizedSeatCodes);
            List<String> markedSeatKeys = new ArrayList<>();
            try {
                redisTemplate.opsForHash().put(reservationKey, "showId", showId.toString());
                redisTemplate.opsForHash().put(reservationKey, "userId", userId.toString());
                redisTemplate.opsForHash().put(reservationKey, "seatQuantity", String.valueOf(normalizedSeatCodes.size()));
                redisTemplate.opsForHash().put(reservationKey, "seatCode", joinedCodes);
                redisTemplate.expire(reservationKey, Duration.ofSeconds(reservationTtlSeconds));

                // Mark each seat reserved in Redis
                for (String seatCode : normalizedSeatCodes) {
                    String seatStateKey = "show:seat-state:" + showId + ":" + seatCode;
                    redisTemplate.opsForValue().set(seatStateKey, reservationId, Duration.ofSeconds(reservationTtlSeconds));
                    markedSeatKeys.add(seatStateKey);
                }
            } catch (RuntimeException e) {
                for (String seatStateKey : markedSeatKeys) {
                    redisTemplate.delete(seatStateKey);
                }
                redisTemplate.delete(reservationKey);
                redisTemplate.opsForValue().increment(countKey, normalizedSeatCodes.size());
                throw e;
            }

            log.info("Soft-reserved seats {} for show={} user={} reservationId={}", joinedCodes, showId, userId, reservationId);
            return reservationId;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SeatUnavailableException("Interrupted while locking seats");
        } finally {
            for (RLock lock : acquiredLocks) {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        }
    }

    /**
     * Seat-level reservation using a Redisson distributed lock, for cases
     * where a single specific seat identity matters.
     */
    public String reserveSpecificSeat(UUID showId, String seatCode, UUID userId) {
        return reserveSeats(showId, List.of(seatCode), userId);
    }

    /**
     * Computes the real-time seat matrix for a show, checking DB bookings and (when enabled) Redis soft reservations.
     */
    public SeatMatrixDto getSeatMatrix(UUID showId) {
        EventShow show = eventShowRepository.findById(showId)
                .orElseThrow(() -> new IllegalArgumentException("Show not found: " + showId));

        int totalSeats = show.getTotalSeats() > 0 ? show.getTotalSeats() : 50;
        int seatsPerRow = 10;
        int numRows = (int) Math.ceil((double) totalSeats / seatsPerRow);

        List<String> rowLabels = new ArrayList<>();
        for (int i = 0; i < numRows; i++) {
            rowLabels.add(getRowLabel(i));
        }

        // Active orders for this show
        List<com.flashticket.order.Order> activeOrders = orderRepository.findByShowIdAndStatusIn(
                showId, List.of(com.flashticket.order.OrderStatus.CONFIRMED, com.flashticket.order.OrderStatus.PENDING_PAYMENT)
        );

        Set<String> explicitlyBookedSeats = new HashSet<>();
        int legacyBookedCount = 0;

        for (com.flashticket.order.Order order : activeOrders) {
            if (order.getSeatCodes() != null && !order.getSeatCodes().isBlank()) {
                for (String code : order.getSeatCodes().split(",")) {
                    String trimmed = code.trim().toUpperCase();
                    if (!trimmed.isEmpty()) {
                        explicitlyBookedSeats.add(trimmed);
                    }
                }
            } else {
                legacyBookedCount += order.getSeatQuantity();
            }
        }

        // Batch-fetch all Redis seat-state keys in a single MGET round trip when Redis is enabled
        List<String> redisValues = null;
        if (redisKafkaEnabled) {
            List<String> seatStateKeys = new ArrayList<>(totalSeats);
            for (int r = 0; r < numRows; r++) {
                String row = rowLabels.get(r);
                for (int num = 1; num <= seatsPerRow && seatStateKeys.size() < totalSeats; num++) {
                    seatStateKeys.add("show:seat-state:" + showId + ":" + row + num);
                }
            }
            redisValues = redisTemplate.opsForValue().multiGet(seatStateKeys);
        }

        List<SeatDto> seats = new ArrayList<>(totalSeats);
        int legacyAssigned = 0;
        int totalBookedCount = 0;
        int seatIndex = 0;

        for (int r = 0; r < numRows; r++) {
            String row = rowLabels.get(r);
            for (int num = 1; num <= seatsPerRow; num++) {
                if (seatIndex >= totalSeats) break;

                String code = row + num;
                boolean isReservedInRedis = redisValues != null
                        && seatIndex < redisValues.size()
                        && redisValues.get(seatIndex) != null;
                boolean isBookedInDb = explicitlyBookedSeats.contains(code);

                boolean isBooked = isReservedInRedis || isBookedInDb;

                if (!isBooked && legacyAssigned < legacyBookedCount) {
                    isBooked = true;
                    legacyAssigned++;
                }

                if (isBooked) {
                    totalBookedCount++;
                }

                seats.add(SeatDto.builder()
                        .code(code)
                        .row(row)
                        .number(num)
                        .status(isBooked ? "BOOKED" : "AVAILABLE")
                        .price(show.getPrice() != null ? show.getPrice() : new java.math.BigDecimal("50.00"))
                        .build());
                seatIndex++;
            }
        }

        int availableCount = Math.max(0, totalSeats - totalBookedCount);

        return SeatMatrixDto.builder()
                .showId(show.getId())
                .showTitle(show.getTitle())
                .venue(show.getVenue())
                .totalSeats(totalSeats)
                .availableSeats(availableCount)
                .bookedSeats(totalBookedCount)
                .price(show.getPrice() != null ? show.getPrice() : new java.math.BigDecimal("50.00"))
                .rows(rowLabels)
                .seatsPerRow(seatsPerRow)
                .seats(seats)
                .build();
    }

    /** Releases a soft reservation idempotently, e.g. if payment fails or order persistence rolls back. */
    public void releaseReservation(UUID showId, String reservationId) {
        releaseReservation(showId, reservationId, 0);
    }

    /** Releases a reservation using Redis when enabled, or increments MongoDB availableSeats directly otherwise. */
    public void releaseReservation(UUID showId, String reservationId, int seatQuantity) {
        if (!redisKafkaEnabled) {
            if (seatQuantity > 0) {
                eventShowRepository.incrementAvailableSeats(showId, seatQuantity);
                log.info("Released {} seats directly in MongoDB for show={} reservationId={}",
                        seatQuantity, showId, reservationId);
            }
            return;
        }
        if (reservationId == null || reservationId.isBlank()) {
            log.debug("Skipping releaseReservation with empty reservationId for show {}", showId);
            return;
        }
        String reservationKey = RESERVATION_KEY_PREFIX + reservationId;
        java.util.Map<Object, Object> entries = redisTemplate.opsForHash().entries(reservationKey);
        if (entries == null || entries.isEmpty()) {
            log.info("Reservation {} for show {} is already released or expired; skipping counter increment", reservationId, showId);
            return;
        }

        String storedShowId = entries.get("showId") != null ? String.valueOf(entries.get("showId")) : null;
        if (storedShowId != null && !storedShowId.equals(showId.toString())) {
            log.warn("Reservation {} belongs to show {}, not {}; refusing to release", reservationId, storedShowId, showId);
            return;
        }

        // Delete first so concurrent release calls cannot double-increment the available counter
        if (!Boolean.TRUE.equals(redisTemplate.delete(reservationKey))) {
            log.info("Reservation {} was already released concurrently; skipping counter increment", reservationId);
            return;
        }

        String qtyStr = entries.get("seatQuantity") != null ? String.valueOf(entries.get("seatQuantity")) : null;
        String seatCodeStr = entries.get("seatCode") != null ? String.valueOf(entries.get("seatCode")) : null;
        int qty = 0;
        if (qtyStr != null) {
            try {
                qty = Math.max(0, Integer.parseInt(qtyStr));
            } catch (NumberFormatException ignored) {}
        }
        if (seatCodeStr != null && !seatCodeStr.isBlank()) {
            String[] codes = seatCodeStr.split(",");
            for (String code : codes) {
                String trimmed = code.trim().toUpperCase();
                if (!trimmed.isEmpty()) {
                    redisTemplate.delete("show:seat-state:" + showId + ":" + trimmed);
                }
            }
        }
        String countKey = AVAILABLE_COUNT_KEY_PREFIX + showId;
        if (qty > 0 && Boolean.TRUE.equals(redisTemplate.hasKey(countKey))) {
            redisTemplate.opsForValue().increment(countKey, qty);
        }
        log.info("Released reservation {} ({} seats) for show {}", reservationId, qty, showId);
    }

    private Set<String> findBookedSeatCodes(UUID showId) {
        Set<String> bookedSeatCodes = new HashSet<>();
        for (com.flashticket.order.Order order : orderRepository.findByShowIdAndStatusIn(
                showId, List.of(com.flashticket.order.OrderStatus.CONFIRMED,
                        com.flashticket.order.OrderStatus.PENDING_PAYMENT))) {
            if (order.getSeatCodes() != null && !order.getSeatCodes().isBlank()) {
                for (String code : order.getSeatCodes().split(",")) {
                    String trimmed = code.trim().toUpperCase();
                    if (!trimmed.isEmpty()) {
                        bookedSeatCodes.add(trimmed);
                    }
                }
            }
        }
        return bookedSeatCodes;
    }

    private Set<String> buildValidSeatCodes(int totalSeats) {
        int seatsPerRow = 10;
        int numRows = (int) Math.ceil((double) totalSeats / seatsPerRow);
        Set<String> valid = new HashSet<>(totalSeats);
        int count = 0;
        for (int r = 0; r < numRows; r++) {
            String row = getRowLabel(r);
            for (int num = 1; num <= seatsPerRow && count < totalSeats; num++) {
                valid.add(row + num);
                count++;
            }
        }
        return valid;
    }

    static String getRowLabel(int rowIndex) {
        StringBuilder label = new StringBuilder();
        int n = rowIndex;
        while (n >= 0) {
            label.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return label.toString();
    }
}
