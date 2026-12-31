package com.flashticket.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface EventShowRepository extends MongoRepository<EventShow, UUID>, EventShowRepositoryCustom {
    List<EventShow> findByShowTimeGreaterThanEqualOrderByShowTimeAsc(Instant from);
}
