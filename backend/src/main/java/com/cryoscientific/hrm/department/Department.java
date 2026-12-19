package com.cryoscientific.hrm.department;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Maps to the "departments" collection in MongoDB.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "departments")
public class Department {

    // MongoDB's primary key (_id). Stored as ObjectId/String.
    @Id
    private String id;

    // Unique short code, e.g., "ENG", "HR", "QA"
    @Indexed(unique = true)
    private String code;

    // Unique department name, e.g., "Cryogenic Engineering"
    @Indexed(unique = true)
    private String name;

    private String description;

    // Links to Employee.employeeId (optional — a new dept may not have a head yet)
    private String headEmployeeId;

    @Builder.Default
    private boolean active = true;

    private Instant createdAt;

    private Instant updatedAt;
}
