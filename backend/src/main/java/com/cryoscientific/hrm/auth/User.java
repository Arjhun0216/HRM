package com.cryoscientific.hrm.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Login account stored in MongoDB "users" collection.
 * Separated from "employees" so authentication and HR profile stay decoupled.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "users")
public class User {

    @Id
    private String id;

    @Indexed(unique = true)
    private String username;

    @Indexed(unique = true)
    private String email;

    // ALWAYS a BCrypt hash, never a plaintext password!
    private String passwordHash;

    private Role role;

    // Links to Employee.employeeId (e.g., "CSS-001"). Null allowed for HR_ADMIN.
    @Indexed(unique = true, sparse = true)
    private String employeeId;

    @Builder.Default
    private boolean active = true;

    @Builder.Default
    private boolean mustChangePassword = false;

    private Instant lastLoginAt;

    private Instant createdAt;
}
