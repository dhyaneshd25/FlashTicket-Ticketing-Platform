package com.flashticket.payment;

import com.flashticket.auth.Role;
import com.flashticket.auth.UserPrincipal;
import com.flashticket.inventory.InventoryService;
import com.flashticket.order.Order;
import com.flashticket.order.OrderRepository;
import com.flashticket.order.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

    @Mock private OrderRepository orderRepository;
    @Mock private PaymentService paymentService;
    @Mock private InventoryService inventoryService;

    private PaymentController controller;

    @BeforeEach
    void setUp() {
        controller = new PaymentController(orderRepository, paymentService, inventoryService);
        ReflectionTestUtils.setField(controller, "redisKafkaEnabled", true);
    }

    @Test
    void simulateFailureRejectsDifferentNonAdminUser() {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(UUID.randomUUID());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        UserPrincipal attacker = new UserPrincipal(
                UUID.randomUUID(), "other@example.com", "pw", "Other",
                List.of(new SimpleGrantedAuthority(Role.USER)));

        ResponseEntity<Map<String, Object>> response = controller.simulateFailure(orderId, attacker);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verify(inventoryService, never()).releaseReservation(order.getShowId(), order.getReservationId());
    }

    @Test
    void simulateFailureRejectsAlreadyConfirmedOrder() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(ownerId);
        order.setStatus(OrderStatus.CONFIRMED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        UserPrincipal owner = new UserPrincipal(
                ownerId, "owner@example.com", "pw", "Owner",
                List.of(new SimpleGrantedAuthority(Role.USER)));

        ResponseEntity<Map<String, Object>> response = controller.simulateFailure(orderId, owner);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        verify(inventoryService, never()).releaseReservation(order.getShowId(), order.getReservationId());
    }

    @Test
    void processPaymentRejectsAlreadyFailedOrder() {
        UUID orderId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(ownerId);
        order.setTotalAmount(new BigDecimal("50.00"));
        order.setStatus(OrderStatus.PAYMENT_FAILED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        UserPrincipal owner = new UserPrincipal(
                ownerId, "owner@example.com", "pw", "Owner",
                List.of(new SimpleGrantedAuthority(Role.USER)));

        ResponseEntity<Map<String, Object>> response = controller.processPayment(orderId, owner);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        verify(paymentService, never()).chargeCustomer(orderId, ownerId, order.getTotalAmount());
    }
}
