package com.flashticket.inventory;

import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.UUID;

@RequiredArgsConstructor
public class EventShowRepositoryCustomImpl implements EventShowRepositoryCustom {

    private final MongoTemplate mongoTemplate;

    @Override
    public boolean decrementAvailableSeats(UUID showId, int quantity) {
        EventShow updated = mongoTemplate.findAndModify(
                Query.query(Criteria.where("_id").is(showId)
                        .and("availableSeats").gte(quantity)),
                new Update().inc("availableSeats", -quantity),
                FindAndModifyOptions.options().returnNew(true),
                EventShow.class);
        return updated != null;
    }

    @Override
    public void incrementAvailableSeats(UUID showId, int quantity) {
        if (quantity <= 0) {
            return;
        }
        mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(showId)),
                new Update().inc("availableSeats", quantity),
                EventShow.class);
    }
}
