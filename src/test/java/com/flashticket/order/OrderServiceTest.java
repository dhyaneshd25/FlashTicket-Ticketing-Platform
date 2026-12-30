package com.flashticket.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashticket.inventory.EventShow;
import com.flashticket.inventory.EventShowRepository;
import com.flashticket.inventory.InventoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OutboxEventRepository outboxEventRepository;
    @Mock private InventoryService inventoryService;
    @Mock private EventShowRepository eventShowRepository;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks private OrderService orderService;

    @Test
    void reserveAndCreateOrderReleasesReservationOnPersistenceFailure() {
        ReflectionTestUtils.setField(orderService, "redisKafkaEnabled", true);
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(inventoryService.reserveSeatCount(showId, userId, 2)).thenReturn("res-123");
        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(new EventShow()));
        when(orderRepository.save(any(Order.class))).thenThrow(new RuntimeException("DB down"));

        assertThrows(RuntimeException.class, () -> orderService.reserveAndCreateOrder(showId, userId, 2));

        verify(inventoryService).releaseReservation(showId, "res-123", 2);
    }

    @Test
    void reserveAndCreateOrderNormalizesAndSortsSeatCodes() {
        ReflectionTestUtils.setField(orderService, "redisKafkaEnabled", true);
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setPrice(new BigDecimal("25.00"));
        when(inventoryService.reserveSeats(showId, List.of("A1", "A2"), userId)).thenReturn("res-456");
        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        Order order = orderService.reserveAndCreateOrder(showId, userId, 2, List.of(" a2 ", "a1"));

        assertEquals("A1,A2", order.getSeatCodes());
        assertEquals(new BigDecimal("50.00"), order.getTotalAmount());
        verify(outboxEventRepository).save(any(OutboxEvent.class));
    }

    @Test
    void reserveAndCreateOrderSkipsOutboxWhenRedisKafkaDisabled() {
        ReflectionTestUtils.setField(orderService, "redisKafkaEnabled", false);
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        EventShow show = new EventShow();
        show.setPrice(new BigDecimal("30.00"));
        when(inventoryService.reserveSeats(showId, List.of("A1"), userId)).thenReturn("mongo-res-1");
        when(eventShowRepository.findById(showId)).thenReturn(Optional.of(show));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        Order order = orderService.reserveAndCreateOrder(showId, userId, 1, List.of("A1"));

        assertEquals("A1", order.getSeatCodes());
        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        verify(outboxEventRepository, never()).save(any(OutboxEvent.class));
    }
}
