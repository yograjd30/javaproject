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
@Document(collection = "bin_readings")
public class BinReading implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    private String id;
    private String binId;
    private String binName;
    private String wasteType;
    private double latitude;
    private double longitude;
    private double fillPercent;     // 0 to 100
    private LocalDateTime recordedAt;
    private boolean emptied;        // true when reading marks an emptying event
    private boolean simulated = true;
}
