package com.waste.wastemanagement.repository;

import com.waste.wastemanagement.model.BinReading;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface BinReadingRepository extends MongoRepository<BinReading, String> {
    List<BinReading> findByBinIdOrderByRecordedAtAsc(String binId);
    List<BinReading> findAllByOrderByRecordedAtAsc();
}
