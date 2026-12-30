package com.flashticket.inventory;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class EventShowSeeder {

    private final EventShowRepository eventShowRepository;
    private final InventoryService inventoryService;

    @EventListener(ApplicationReadyEvent.class)
    public void seedInitialShows() {
        if (eventShowRepository.count() > 0) {
            return;
        }

        Instant now = Instant.now();
        List<EventShow> defaults = List.of(
                buildShow(
                        "a1b2c3d4-e5f6-7a8b-9c0d-1e2f3a4b5c6d",
                        "Coldplay: Music of the Spheres - Live in Mumbai",
                        "DY Patil Stadium, Navi Mumbai",
                        now.plus(Duration.ofDays(7)),
                        100,
                        new BigDecimal("75.00")
                ),
                buildShow(
                        "b2c3d4e5-f6a7-8b9c-0d1e-2f3a4b5c6d7e",
                        "Midnight Sessions: Electronic Flash Festival",
                        "Grand Arena, Mumbai",
                        now.plus(Duration.ofDays(14)),
                        250,
                        new BigDecimal("50.00")
                ),
                buildShow(
                        "c3d4e5f6-a7b8-9c0d-1e2f-3a4b5c6d7e8f",
                        "A.R. Rahman Live in Concert",
                        "Mahalaxmi Race Course, Mumbai",
                        now.plus(Duration.ofDays(21)),
                        150,
                        new BigDecimal("90.00")
                ),
                buildShow(
                        "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f90",
                        "Stand-Up Comedy Flash Night",
                        "NCPA Tata Theatre, Mumbai",
                        now.plus(Duration.ofDays(28)),
                        80,
                        new BigDecimal("30.00")
                )
        );

        List<EventShow> saved = eventShowRepository.saveAll(defaults);
        for (EventShow show : saved) {
            try {
                inventoryService.seedAvailability(show.getId(), show.getAvailableSeats());
            } catch (Exception e) {
                log.warn("Could not seed Redis availability for show '{}': {}", show.getTitle(), e.getMessage());
            }
            log.info("Seeded default show: id={} title='{}' seats={}", show.getId(), show.getTitle(), show.getTotalSeats());
        }
    }

    private EventShow buildShow(String id, String title, String venue, Instant showTime, int totalSeats, BigDecimal price) {
        EventShow show = new EventShow();
        show.setId(UUID.fromString(id));
        show.setTitle(title);
        show.setVenue(venue);
        show.setShowTime(showTime);
        show.setTotalSeats(totalSeats);
        show.setAvailableSeats(totalSeats);
        show.setPrice(price);
        return show;
    }
}
