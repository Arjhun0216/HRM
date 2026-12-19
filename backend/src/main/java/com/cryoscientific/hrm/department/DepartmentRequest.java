package com.cryoscientific.hrm.department;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO for incoming CREATE/UPDATE requests.
 * Keeps client input separate from our MongoDB @Document entity.
 */
public record DepartmentRequest(
        @NotBlank(message = "Department code is required.")
        @Size(max = 20, message = "Code must not exceed 20 characters.")
        String code,

        @NotBlank(message = "Department name is required.")
        @Size(max = 100, message = "Name must not exceed 100 characters.")
        String name,

        @Size(max = 300, message = "Description must not exceed 300 characters.")
        String description,

        String headEmployeeId,

        Boolean active
) {
}
