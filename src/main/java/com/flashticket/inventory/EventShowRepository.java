package com.flashticket.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.UUID;

public interface EventShowRepository extends MongoRepository<EventShow, UUID>, EventShowRepositoryCustom {
}
