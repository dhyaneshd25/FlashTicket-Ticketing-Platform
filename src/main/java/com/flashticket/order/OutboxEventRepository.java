package com.flashticket.order;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends MongoRepository<OutboxEvent, UUID> {
    List<OutboxEvent> findTop100ByStatusInOrderByCreatedAtAsc(List<OutboxStatus> statuses);
    long countByStatus(OutboxStatus status);
    List<OutboxEvent> findTop15ByOrderByCreatedAtDesc();
}
