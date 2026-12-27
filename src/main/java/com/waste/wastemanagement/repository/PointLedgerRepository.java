package com.waste.wastemanagement.repository;

import com.waste.wastemanagement.model.PointLedger;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface PointLedgerRepository extends MongoRepository<PointLedger, String> {
    List<PointLedger> findByUsernameOrderByCreatedAtDesc(String username);
    List<PointLedger> findByReferenceId(String referenceId);
    List<PointLedger> findByYearMonth(String yearMonth);
    long countByUsernameAndAwardDateAndReasonIn(String username, String awardDate, List<String> reasons);
    boolean existsByUsernameAndReferenceIdAndReasonIn(String username, String referenceId, List<String> reasons);
    boolean existsByUsernameAndReferenceIdAndReason(String username, String referenceId, String reason);
}
