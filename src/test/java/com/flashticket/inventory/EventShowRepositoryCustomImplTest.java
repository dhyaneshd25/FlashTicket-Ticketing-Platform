package com.flashticket.inventory;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventShowRepositoryCustomImplTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private EventShowRepositoryCustomImpl repository;

    @Test
    void decrementAvailableSeatsIsAtomicAndRequiresSufficientInventory() {
        UUID showId = UUID.randomUUID();
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(EventShow.class)))
                .thenReturn(new EventShow());

        assertTrue(repository.decrementAvailableSeats(showId, 3));

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).findAndModify(
                query.capture(), update.capture(), any(FindAndModifyOptions.class), eq(EventShow.class));

        Document inventoryCondition = query.getValue().getQueryObject().get("availableSeats", Document.class);
        assertEquals(3, inventoryCondition.get("$gte"));
        assertEquals(-3, update.getValue().getUpdateObject().get("$inc", Document.class).get("availableSeats"));
    }

    @Test
    void decrementAvailableSeatsReturnsFalseWhenShowIsMissingOrInventoryIsInsufficient() {
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(EventShow.class)))
                .thenReturn(null);

        assertFalse(repository.decrementAvailableSeats(UUID.randomUUID(), 1));
    }

    @Test
    void incrementAvailableSeatsRestoresInventoryAtomically() {
        UUID showId = UUID.randomUUID();
        repository.incrementAvailableSeats(showId, 2);

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateFirst(any(Query.class), update.capture(), eq(EventShow.class));
        assertEquals(2, update.getValue().getUpdateObject().get("$inc", Document.class).get("availableSeats"));
    }
}
