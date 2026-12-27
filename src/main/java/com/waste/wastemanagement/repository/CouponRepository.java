package com.waste.wastemanagement.repository;

import com.waste.wastemanagement.model.Coupon;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface CouponRepository extends MongoRepository<Coupon, String> {
    List<Coupon> findByActiveTrueOrderByCostAsc();
    List<Coupon> findAllByOrderByCostAsc();
}
