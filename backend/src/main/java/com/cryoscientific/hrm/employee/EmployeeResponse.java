package com.cryoscientific.hrm.employee;

import java.time.Instant;
import java.time.LocalDate;

public record EmployeeResponse(
        String id,
        String employeeId,
        String fullName,
        String email,
        String phone,
        String profilePhotoUrl,
        String departmentId,
        String designation,
        LocalDate joiningDate,
        EmploymentType employmentType,
        String reportingManagerId,
        EmploymentStatus employmentStatus,
        EmergencyContact emergencyContact,
        Address address,
        BankDetails bankDetails,
        String shiftId,
        Instant createdAt,
        Instant updatedAt
) {
    public static EmployeeResponse from(Employee emp) {
        return new EmployeeResponse(
                emp.getId(),
                emp.getEmployeeId(),
                emp.getFullName(),
                emp.getEmail(),
                emp.getPhone(),
                emp.getProfilePhotoUrl(),
                emp.getDepartmentId(),
                emp.getDesignation(),
                emp.getJoiningDate(),
                emp.getEmploymentType(),
                emp.getReportingManagerId(),
                emp.getEmploymentStatus(),
                emp.getEmergencyContact(),
                emp.getAddress(),
                emp.getBankDetails(),
                emp.getShiftId(),
                emp.getCreatedAt(),
                emp.getUpdatedAt()
        );
    }
}
