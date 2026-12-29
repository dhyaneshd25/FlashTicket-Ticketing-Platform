package com.flashticket.simulation;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/simulation")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "flashticket.redis.kafka.enabled", havingValue = "true")
public class SimulationController {

    private final SimulationService simulationService;

    @PostMapping("/trace")
    public ResponseEntity<SimulationDto.TraceResponse> runTrace(@RequestBody(required = false) TraceRequest request) {
        UUID showId = (request != null && request.getShowId() != null) ? request.getShowId() : UUID.randomUUID();
        String seatCode = (request != null && request.getSeatCode() != null) ? request.getSeatCode() : "A1";
        log.info("Running architectural simulation trace for seat={}", seatCode);
        return ResponseEntity.ok(simulationService.runArchitectureTrace(showId, seatCode));
    }

    @PostMapping("/burst")
    public ResponseEntity<SimulationDto.BurstResponse> runBurst(@RequestBody(required = false) BurstRequest request) {
        int users = (request != null && request.getConcurrentUsers() > 0) ? request.getConcurrentUsers() : 50;
        int seats = (request != null && request.getAvailableSeats() > 0) ? request.getAvailableSeats() : 10;
        log.info("Running flash sale burst simulation: users={} seats={}", users, seats);
        return ResponseEntity.ok(simulationService.runBurstSimulation(users, seats));
    }

    @GetMapping("/telemetry")
    public ResponseEntity<SimulationDto.ArchitectureTelemetry> getTelemetry() {
        return ResponseEntity.ok(simulationService.getArchitectureTelemetry());
    }

    @GetMapping("/redis-keys")
    public ResponseEntity<List<SimulationDto.RedisKeyItem>> getRedisKeys() {
        return ResponseEntity.ok(simulationService.getLiveRedisKeys());
    }

    @GetMapping("/outbox-events")
    public ResponseEntity<List<SimulationDto.OutboxRowItem>> getOutboxEvents() {
        return ResponseEntity.ok(simulationService.getLiveOutboxEvents());
    }

    @GetMapping("/kafka-topics")
    public ResponseEntity<List<SimulationDto.KafkaTopicItem>> getKafkaTopics() {
        return ResponseEntity.ok(simulationService.getLiveKafkaMetadata());
    }

    @Data
    public static class TraceRequest {
        private UUID showId;
        private String seatCode;
    }

    @Data
    public static class BurstRequest {
        private int concurrentUsers = 50;
        private int availableSeats = 10;
    }
}
