package com.waste.wastemanagement.repository;

import com.waste.wastemanagement.model.CouponRedemption;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface CouponRedemptionRepository extends MongoRepository<CouponRedemption, String> {
    List<CouponRedemption> findByUsernameOrderByCreatedAtDesc(String username);
    List<CouponRedemption> findByStatusAndExpiresAtBefore(String status, LocalDateTime now);
    CouponRedemption findByCode(String code);
}
