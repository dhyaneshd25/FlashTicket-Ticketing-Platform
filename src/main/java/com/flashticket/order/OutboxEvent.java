package com.flashticket.order;

import com.flashticket.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.UUID;

/**
 * Transactional Outbox row. Written in the SAME database transaction as the
 * Order entity, so either both are committed or neither is — no distributed
 * transaction needed. A separate relay process ships PENDING rows to Kafka
 * and marks them DISPATCHED, giving at-least-once delivery.
 */
@Getter
@Setter
@Document(collection = "outbox_events")
public class OutboxEvent extends BaseEntity {

    @Id
    private UUID id = UUID.randomUUID();

    private String aggregateType;

    private String aggregateId;

    private String eventType;

    private String payload;

    private OutboxStatus status = OutboxStatus.PENDING;
}
