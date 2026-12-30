package com.flashticket.inventory;

import java.util.UUID;

public interface EventShowRepositoryCustom {
    boolean decrementAvailableSeats(UUID showId, int quantity);
    void incrementAvailableSeats(UUID showId, int quantity);
}
