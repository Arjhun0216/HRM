package com.cryoscientific.hrm.department;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO for CREATE/UPDATE requests.
 * Only "name" is required — "code" is auto-generated from the name when omitted.
 */
public record DepartmentRequest(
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
