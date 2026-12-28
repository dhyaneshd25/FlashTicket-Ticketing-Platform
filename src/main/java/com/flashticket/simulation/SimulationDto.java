package com.flashticket.simulation;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

public class SimulationDto {

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TraceStep {
        private int stepNumber;
        private String component;      // REDIS, POSTGRESQL, OUTBOX, KAFKA, CONSUMER
        private String action;         // e.g. "Redis Atomic DECRBY", "Outbox Insertion", "Kafka Publish"
        private String details;
        private String keyOrTopic;
        private long durationMicros;
        private String status;         // SUCCESS, REJECTED, INFO
        private Map<String, Object> metadata;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TraceResponse {
        private String simulationId;
        private String showTitle;
        private String seatCode;
        private long totalDurationMillis;
        private boolean success;
        private List<TraceStep> steps;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BurstResponse {
        private String simulationId;
        private int requestedUsers;
        private int seatsInPool;
        private int successfulReservations;
        private int rejectedOversold;
        private long totalDurationMillis;
        private double simulatedRps;
        private boolean zeroOversellingVerified;
        private List<String> executionLogs;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ArchitectureTelemetry {
        private boolean redisConnected;
        private long redisPingMicros;
        private long totalOutboxEvents;
        private long pendingOutboxEvents;
        private long publishedOutboxEvents;
        private long totalDbOrders;
        private List<String> activeKafkaTopics;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RedisKeyItem {
        private String key;
        private String type;
        private Long ttlSeconds;
        private String valuePreview;
        private String purpose;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OutboxRowItem {
        private String id;
        private String aggregateType;
        private String aggregateId;
        private String eventType;
        private String status;
        private String createdAt;
        private String payloadPreview;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KafkaTopicItem {
        private String name;
        private int partitions;
        private int replicas;
        private String consumerGroups;
        private String purpose;
    }
}
