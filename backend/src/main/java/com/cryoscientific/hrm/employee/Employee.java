package com.cryoscientific.hrm.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Maps to the "employees" collection in MongoDB.
 *
 * Notice: NO biometric device user ID or fingerprint/face templates are stored here.
 * Device identity mapping lives separately in "device_users" (Step 6).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "employees")
public class Employee {

    // MongoDB internal primary key (_id)
    @Id
    private String id;

    // CryoScientific's human-readable unique ID, e.g., "CSS-001"
    @Indexed(unique = true)
    private String employeeId;

    private String fullName;

    @Indexed(unique = true)
    private String email;

    private String phone;

    private String profilePhotoUrl;

    // References Department.id
    @Indexed
    private String departmentId;

    private String designation;

    // Date-only (no timezone confusion)
    private LocalDate joiningDate;

    private EmploymentType employmentType;

    // References another Employee.employeeId (nullable for top-level leadership)
    private String reportingManagerId;

    @Indexed
    @Builder.Default
    private EmploymentStatus employmentStatus = EmploymentStatus.ACTIVE;

    // Nested sub-documents (MongoDB strength!)
    private EmergencyContact emergencyContact;

    private Address address;

    private BankDetails bankDetails;

    // Assigned shift ID (wired up in a later step)
    private String shiftId;

    // Optional per-employee granted leave overrides (set by Admin or Team Lead; null = use company policy default)
    private Double casualMonthlyQuota;
    private Double sickYearlyQuota;
    private Double wfhWeeklyQuota;

    private Instant createdAt;

    private Instant updatedAt;
}
