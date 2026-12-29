package com.flashticket.inventory;

import com.flashticket.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Document(collection = "event_shows")
public class EventShow extends BaseEntity {

    @Id
    private UUID id = UUID.randomUUID();

    private String title;

    private String venue;

    private Instant showTime;

    private int totalSeats;

    private int availableSeats;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price = new BigDecimal("50.00");

    public BigDecimal getPrice() {
        return price != null ? price : new BigDecimal("50.00");
    }
}
