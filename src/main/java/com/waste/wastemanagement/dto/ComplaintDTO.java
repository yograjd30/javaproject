package com.waste.wastemanagement.dto;

import lombok.Data;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Data
public class ComplaintDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    private String id;
    private String userName;
    private String location;
    private String issue;
    private String status;
    private String assignedWorker;

    private String wasteType;
    private Double latitude;
    private Double longitude;
    private List<String> reporters = new ArrayList<>();
    private int reportCount;
    private String priority;
    private boolean photoVerified;
    private String beforePhotoUrl;
    private String afterPhotoUrl;
    private Double verifiedDistanceMeters;
    private String citizenConfirmation;
    private String reopenReason;
    private boolean rewardsProcessed;
    private String rejectionReason;
}
