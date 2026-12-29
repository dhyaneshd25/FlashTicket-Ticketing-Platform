package com.flashticket.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashticket.idempotency.IdempotencyService;
import com.flashticket.inventory.InventoryService;
import com.flashticket.order.Order;
import com.flashticket.order.OrderRepository;
import com.flashticket.order.OrderStatus;
import com.flashticket.order.event.OrderCreatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventListenerTest {

    @Mock private PaymentService paymentService;
    @Mock private OrderRepository orderRepository;
    @Mock private InventoryService inventoryService;
    @Mock private IdempotencyService idempotencyService;
    @Mock private KafkaTemplate<String, String> kafkaTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private PaymentEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new PaymentEventListener(
                paymentService, orderRepository, inventoryService, idempotencyService, objectMapper, kafkaTemplate);
        ReflectionTestUtils.setField(listener, "paymentConfirmedTopic", "payments.v1");
    }

    @Test
    void onOrderCreatedSkipsOrderNotPendingPayment() throws Exception {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        order.setId(orderId);
        order.setStatus(OrderStatus.PAYMENT_FAILED);

        OrderCreatedEvent event = new OrderCreatedEvent(
                "evt-1", orderId, UUID.randomUUID(), UUID.randomUUID(), 1, new BigDecimal("50.00"));
        when(idempotencyService.isAlreadyProcessed("payment-evt-1")).thenReturn(false);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        listener.onOrderCreated(objectMapper.writeValueAsString(event));

        verify(paymentService, never()).chargeCustomer(any(), any(), any());
        verify(orderRepository, never()).save(any());
        verify(idempotencyService).markProcessed("payment-evt-1");
    }

    @Test
    void onOrderCreatedReleasesReservationWhenChargeFails() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID showId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = new Order();
        order.setId(orderId);
        order.setShowId(showId);
        order.setUserId(userId);
        order.setReservationId("res-99");
        order.setStatus(OrderStatus.PENDING_PAYMENT);

        OrderCreatedEvent event = new OrderCreatedEvent(
                "evt-2", orderId, showId, userId, 1, new BigDecimal("50.00"));
        when(idempotencyService.isAlreadyProcessed("payment-evt-2")).thenReturn(false);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(paymentService.chargeCustomer(orderId, userId, new BigDecimal("50.00"))).thenReturn(false);
        when(kafkaTemplate.send(eq("payments.v1"), eq(orderId.toString()), anyString()))
                .thenReturn(CompletableFuture.completedFuture((SendResult<String, String>) null));

        listener.onOrderCreated(objectMapper.writeValueAsString(event));

        verify(inventoryService).releaseReservation(showId, "res-99");
        verify(idempotencyService).markProcessed("payment-evt-2");
    }
}
