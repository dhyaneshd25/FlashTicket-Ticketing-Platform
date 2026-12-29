package com.flashticket.order;

import com.flashticket.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Document(collection = "orders")
public class Order extends BaseEntity {

    @Id
    private UUID id = UUID.randomUUID();

    private UUID showId;

    private UUID userId;

    private String reservationId;

    private int seatQuantity;

    private String seatCodes;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalAmount;

    private OrderStatus status;
}
