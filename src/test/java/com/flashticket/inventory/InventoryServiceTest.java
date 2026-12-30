package com.flashticket.inventory;

import com.flashticket.order.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private RedissonClient redissonClient;
    @Mock private EventShowRepository eventShowRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private HashOperations<String, Object, Object> hashOperations;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private RLock lock1;
    @Mock private RLock lock2;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(redisTemplate, redissonClient, eventShowRepository, orderRepository);
        ReflectionTestUtils.setField(inventoryService, "redisKafkaEnabled", true);
        ReflectionTestUtils.setField(inventoryService, "reservationTtlSeconds", 600L);
    }

    @Test
    void releaseReservationSkipsMissingOrExpiredReservation() {
        UUID showId = UUID.randomUUID();
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("show:reservation:missing-id")).thenReturn(Collections.emptyMap());

        inventoryService.releaseReservation(showId, "missing-id");

        verify(redisTemplate, never()).delete(anyString());
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    void releaseReservationRefusesMismatchedShowId() {
        UUID showId = UUID.randomUUID();
        UUID otherShowId = UUID.randomUUID();
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("show:reservation:res-1"))
                .thenReturn(Map.of("showId", otherShowId.toString(), "seatQuantity", "2"));

        inventoryService.releaseReservation(showId, "res-1");

        verify(redisTemplate, never()).delete(anyString());
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    void releaseReservationPreventsDoubleIncrementWhenDeletedConcurrently() {
        UUID showId = UUID.randomUUID();
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("show:reservation:res-1"))
                .thenReturn(Map.of("showId", showId.toString(), "seatQuantity", "2", "seatCode", "A1,A2"));
        when(redisTemplate.delete("show:reservation:res-1")).thenReturn(false);

        inventoryService.releaseReservation(showId, "res-1");

        verify(redisTemplate, never()).opsForValue();
        verify(redisTemplate, never()).delete("show:seat-state:" + showId + ":A1");
    }

    @Test
    void reserveSeatsRejectsInvalidSeatCodeForShow() {
        UUID showId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setId(showId);
        show.setTotalSeats(20);
        show.setAvailableSeats(20);
        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));

        assertThrows(IllegalArgumentException.class,
                () -> inventoryService.reserveSeats(showId, List.of("Z99"), UUID.randomUUID()));
    }

    @Test
    void reserveSeatsAcquiresLocksInSortedCanonicalOrder() throws Exception {
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setId(showId);
        show.setTotalSeats(20);
        show.setAvailableSeats(20);

        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));
        when(orderRepository.findByShowIdAndStatusIn(eq(showId), anyList())).thenReturn(List.of());
        when(redisTemplate.hasKey(anyString())).thenReturn(true, false, false);
        when(redissonClient.getLock("show:seat-lock:" + showId + ":A1")).thenReturn(lock1);
        when(redissonClient.getLock("show:seat-lock:" + showId + ":A2")).thenReturn(lock2);
        when(lock1.tryLock(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true);
        when(lock2.tryLock(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true);
        when(lock1.isHeldByCurrentThread()).thenReturn(true);
        when(lock2.isHeldByCurrentThread()).thenReturn(true);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(valueOperations.decrement("show:available-count:" + showId, 2)).thenReturn(18L);

        inventoryService.reserveSeats(showId, List.of("a2", "a1"), userId);

        InOrder order = inOrder(redissonClient);
        order.verify(redissonClient).getLock("show:seat-lock:" + showId + ":A1");
        order.verify(redissonClient).getLock("show:seat-lock:" + showId + ":A2");
    }

    @Test
    void getRowLabelHandlesMoreThan26Rows() {
        assertEquals("A", InventoryService.getRowLabel(0));
        assertEquals("Z", InventoryService.getRowLabel(25));
        assertEquals("AA", InventoryService.getRowLabel(26));
        assertEquals("AB", InventoryService.getRowLabel(27));
    }

    @Test
    void getSeatMatrixUsesMultiGetInSingleRoundTrip() {
        UUID showId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setId(showId);
        show.setTitle("Test Show");
        show.setVenue("Arena");
        show.setTotalSeats(3);
        show.setPrice(new BigDecimal("40.00"));

        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));
        when(orderRepository.findByShowIdAndStatusIn(eq(showId), anyList())).thenReturn(List.of());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(anyList())).thenReturn(Arrays.asList(null, "res-1", null));

        SeatMatrixDto matrix = inventoryService.getSeatMatrix(showId);

        assertEquals(3, matrix.getTotalSeats());
        assertEquals(1, matrix.getBookedSeats());
        assertEquals(2, matrix.getAvailableSeats());
        assertEquals("BOOKED", matrix.getSeats().get(1).getStatus());
        verify(valueOperations).multiGet(any());
        verify(redisTemplate, never()).hasKey(anyString());
    }

    @Test
    void mongoFallbackBooksAndReleasesWithoutTouchingRedis() {
        ReflectionTestUtils.setField(inventoryService, "redisKafkaEnabled", false);
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setId(showId);
        show.setTitle("Test Show");
        show.setVenue("Arena");
        show.setTotalSeats(10);
        show.setAvailableSeats(10);
        show.setPrice(new BigDecimal("50.00"));

        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));
        when(orderRepository.findByShowIdAndStatusIn(eq(showId), anyList())).thenReturn(List.of());
        when(eventShowRepository.decrementAvailableSeats(showId, 2)).thenReturn(true);

        String reservationId = inventoryService.reserveSeats(showId, List.of("A1", "A2"), userId);
        SeatMatrixDto matrix = inventoryService.getSeatMatrix(showId);
        inventoryService.releaseReservation(showId, reservationId, 2);

        assertEquals(10, matrix.getTotalSeats());
        verify(eventShowRepository).decrementAvailableSeats(showId, 2);
        verify(eventShowRepository).incrementAvailableSeats(showId, 2);
        verify(redisTemplate, never()).opsForValue();
        verify(redissonClient, never()).getLock(anyString());
    }
}
