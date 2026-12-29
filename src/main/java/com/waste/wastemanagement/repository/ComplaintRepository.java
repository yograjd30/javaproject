package com.waste.wastemanagement.repository;

import com.waste.wastemanagement.model.Complaint;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ComplaintRepository extends MongoRepository<Complaint, String> {
    List<Complaint> findByAssignedWorker(String worker);
    List<Complaint> findByStatusInAndWasteType(List<String> statuses, String wasteType);
    List<Complaint> findByReportersContainingOrUserName(String reporter, String userName);
}
