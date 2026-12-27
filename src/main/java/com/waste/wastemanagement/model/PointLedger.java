package com.waste.wastemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "point_ledger")
public class PointLedger implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    private String id;
    private String username;
    private int delta;              // positive = earned/refund, negative = spent/reversal
    private int balanceAfter;
    private String reason;          // REPORT_VERIFIED_PRIMARY, REPORT_VERIFIED_MERGED, REPORT_REJECTED_REVERSAL, COUPON_REDEEMED, COUPON_EXPIRED_REFUND
    private String description;
    private String referenceId;     // complaintId or redemptionId
    private String awardDate;       // YYYY-MM-DD (used for max 3 rewarded reports/day)
    private String yearMonth;       // YYYY-MM (used for monthly leaderboard)
    private LocalDateTime createdAt;
}
