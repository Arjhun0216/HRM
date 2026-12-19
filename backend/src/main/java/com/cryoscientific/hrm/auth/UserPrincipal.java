package com.cryoscientific.hrm.auth;

/**
 * Lightweight identity object placed inside Spring's SecurityContext after JWT validation.
 * Notice: controllers read userId / role / employeeId from THIS object, never from client params!
 */
public record UserPrincipal(
        String id,
        String username,
        String email,
        Role role,
        String employeeId
) {
}
