package com.waste.wastemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "complaints")
public class Complaint implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    private String id;
    private String userName;
    private String location;
    private String issue;
    private String status;          // NEW, ASSIGNED, CLEANED
    private String assignedWorker;  // worker username

    private String wasteType;       // ORGANIC, PLASTIC, E_WASTE, CONSTRUCTION, MEDICAL, MIXED
    private Double latitude;
    private Double longitude;
    private List<String> reporters = new ArrayList<>();
    private String priority = "NORMAL"; // NORMAL, HIGH, URGENT

    private boolean photoVerified;
    private String beforePhotoUrl;
    private String afterPhotoUrl;
    private Double verifiedDistanceMeters;
    private String citizenConfirmation; // PENDING, CONFIRMED, REOPENED
    private String reopenReason;
    private boolean rewardsProcessed;
    private String rejectionReason;
}

