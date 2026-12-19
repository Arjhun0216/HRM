package com.cryoscientific.hrm.employee;

import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Employee Self-Service endpoint:
 * Always reads employeeId from the verified JWT — NEVER from a URL or query parameter!
 * That guarantees Employee A can never peek at Employee B's record.
 */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class ProfileController {

    private final EmployeeRepository employeeRepository;

    @GetMapping("/profile")
    public EmployeeResponse myProfile(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal.employeeId() == null || principal.employeeId().isBlank()) {
            throw ApiException.notFound("No employee profile is linked to this account.");
        }
        Employee employee = employeeRepository.findByEmployeeId(principal.employeeId())
                .orElseThrow(() -> ApiException.notFound("Employee profile not found."));
        return EmployeeResponse.from(employee);
    }
}
