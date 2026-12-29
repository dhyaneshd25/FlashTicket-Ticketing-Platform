package com.flashticket.admin;

import com.flashticket.admin.dto.AdminStatsDto;
import com.flashticket.admin.dto.UpdateRoleRequest;
import com.flashticket.auth.Role;
import com.flashticket.auth.User;
import com.flashticket.auth.UserRepository;
import com.flashticket.inventory.EventShowRepository;
import com.flashticket.order.Order;
import com.flashticket.order.OrderRepository;
import com.flashticket.order.OrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

    @Mock private UserRepository userRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private EventShowRepository eventShowRepository;

    @InjectMocks private AdminController controller;

    @Test
    void getStatsIgnoresNullTotalAmountOnConfirmedOrders() {
        Order confirmedWithAmount = new Order();
        confirmedWithAmount.setStatus(OrderStatus.CONFIRMED);
        confirmedWithAmount.setTotalAmount(new BigDecimal("75.00"));

        Order confirmedNullAmount = new Order();
        confirmedNullAmount.setStatus(OrderStatus.CONFIRMED);
        confirmedNullAmount.setTotalAmount(null);

        when(orderRepository.findAll()).thenReturn(List.of(confirmedWithAmount, confirmedNullAmount));

        AdminStatsDto stats = controller.getStats().getBody();
        assertEquals(new BigDecimal("75.00"), stats.getTotalRevenue());
    }

    @Test
    void updateUserRoleRejectsInvalidRoleString() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).email("u@example.com").role(Role.USER).build();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateUserRole(userId, new UpdateRoleRequest("SUPERUSER")));
    }

    @Test
    void roleFromStringDefaultsBlankAndRejectsUnknown() {
        assertEquals(Role.ROLE_USER, Role.fromString(null));
        assertEquals(Role.ROLE_USER, Role.fromString("  "));
        assertEquals(Role.ROLE_ADMIN, Role.fromString("admin"));
        assertThrows(IllegalArgumentException.class, () -> Role.fromString("BOGUS"));
    }
}
