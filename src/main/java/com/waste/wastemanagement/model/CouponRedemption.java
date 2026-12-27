package com.waste.wastemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "coupon_redemptions")
public class CouponRedemption implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    private String id;
    private String username;
    private String couponId;
    private String couponName;
    private int cost;

    @Indexed(unique = true)
    private String code;            // one-time uppercase code

    private String status;          // ACTIVE, USED, EXPIRED_REFUNDED
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
    private LocalDateTime usedAt;
    private String usedBy;          // CANTEEN staff username
    private LocalDateTime refundedAt;
}
