package com.waste.wastemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.io.Serializable;

@Data
@Document(collection = "users")
@AllArgsConstructor
@NoArgsConstructor
public class AppUser implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    private String id;

    private String username;
    private String password;
    private String role; // USER, ADMIN, WORKER, CANTEEN

    private String displayName;
    private String department;
    private int greenPoints = 0;

    public AppUser(String id, String username, String password, String role) {
        this.id = id;
        this.username = username;
        this.password = password;
        this.role = role;
        this.displayName = username;
        this.department = "General";
        this.greenPoints = 0;
    }
}
