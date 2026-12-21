package com.cryoscientific.hrm.employee;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EmployeeRequest(
        @NotBlank(message = "Employee ID is required (e.g., CSS-001).")
        @Size(max = 30, message = "Employee ID must not exceed 30 characters.")
        String employeeId,

        @NotBlank(message = "Full name is required.")
        @Size(max = 120, message = "Full name must not exceed 120 characters.")
        String fullName,

        @NotBlank(message = "Email is required.")
        @Email(message = "Provide a valid email address.")
        String email,

        @Size(max = 25, message = "Phone must not exceed 25 characters.")
        String phone,

        String profilePhotoUrl,

        // Optional — terminal-imported employees can have their department assigned later
        String departmentId,

        String designation,

        // Optional — defaults to today if omitted in simplified Add Employee form
        LocalDate joiningDate,

        // Optional — defaults to FULL_TIME if omitted
        EmploymentType employmentType,

        String reportingManagerId,

        EmploymentStatus employmentStatus,

        EmergencyContact emergencyContact,

        Address address,

        BankDetails bankDetails,

        // Optional DeviceUser.id to link an available (unlinked) biometric machine ID when creating/updating
        String machineUserRecordId
) {
}
