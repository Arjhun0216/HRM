package com.cryoscientific.hrm.department;

import java.time.Instant;

/**
 * DTO returned to clients.
 */
public record DepartmentResponse(
        String id,
        String code,
        String name,
        String description,
        String headEmployeeId,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
    public static DepartmentResponse from(Department dept) {
        return new DepartmentResponse(
                dept.getId(),
                dept.getCode(),
                dept.getName(),
                dept.getDescription(),
                dept.getHeadEmployeeId(),
                dept.isActive(),
                dept.getCreatedAt(),
                dept.getUpdatedAt()
        );
    }
}
