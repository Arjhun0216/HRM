package com.cryoscientific.hrm.employee;

import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.User;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentService departmentService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Value("${app.employee.default-password:1234567890}")
    private String defaultEmployeePassword;

    public EmployeeResponse create(EmployeeRequest request) {
        return create(request, null);
    }

    public EmployeeResponse create(EmployeeRequest request, UserPrincipal actor) {
        String employeeId = request.employeeId().trim().toUpperCase(Locale.ROOT);
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        // Verify referenced department exists only when provided
        if (request.departmentId() != null && !request.departmentId().isBlank()) {
            departmentService.getOrThrow(request.departmentId());
        }

        if (employeeRepository.existsByEmployeeId(employeeId)) {
            throw ApiException.conflict("Employee ID already exists: " + employeeId);
        }
        if (employeeRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Email already exists: " + email);
        }

        Instant now = Instant.now();
        Employee employee = Employee.builder()
                .employeeId(employeeId)
                .fullName(request.fullName().trim())
                .email(email)
                .phone(request.phone())
                .profilePhotoUrl(request.profilePhotoUrl())
                .departmentId((request.departmentId() == null || request.departmentId().isBlank()) ? null : request.departmentId())
                .designation((request.designation() == null || request.designation().isBlank()) ? "Staff" : request.designation().trim())
                .joiningDate(request.joiningDate())
                .employmentType(request.employmentType())
                .reportingManagerId(request.reportingManagerId())
                .employmentStatus(request.employmentStatus() != null
                        ? request.employmentStatus()
                        : EmploymentStatus.ACTIVE)
                .emergencyContact(request.emergencyContact())
                .address(request.address())
                .createdAt(now)
                .updatedAt(now)
                .build();

        Employee saved = employeeRepository.save(employee);

        // Auto-provision linked EMPLOYEE login account with username = full name (lowercased)
        if (!userRepository.existsByEmployeeId(employeeId) && !userRepository.existsByEmail(email)) {
            String baseUsername = saved.getFullName().trim().toLowerCase(Locale.ROOT);
            String username = userRepository.existsByUsername(baseUsername)
                    ? baseUsername + " " + employeeId.toLowerCase(Locale.ROOT)
                    : baseUsername;

            User account = User.builder()
                    .username(username)
                    .email(email)
                    .passwordHash(passwordEncoder.encode(defaultEmployeePassword))
                    .role(Role.EMPLOYEE)
                    .employeeId(employeeId)
                    .active(true)
                    .mustChangePassword(true)
                    .createdAt(now)
                    .build();
            userRepository.save(account);
        }

        auditService.record(actor, "EMPLOYEE_CREATED", "employees", saved.getId(),
                Map.of("summary", "Registered employee " + saved.getFullName() + " (" + employeeId + ")",
                        "employeeId", employeeId));

        return EmployeeResponse.from(saved);
    }

    public List<EmployeeResponse> findAll(String departmentId) {
        List<Employee> employees = (departmentId != null && !departmentId.isBlank())
                ? employeeRepository.findByDepartmentId(departmentId.trim())
                : employeeRepository.findAll();
        return employees.stream().map(EmployeeResponse::from).toList();
    }

    public EmployeeResponse findById(String id) {
        return EmployeeResponse.from(getOrThrow(id));
    }

    public EmployeeResponse update(String id, EmployeeRequest request) {
        Employee existing = getOrThrow(id);
        String nextEmployeeId = request.employeeId().trim().toUpperCase(Locale.ROOT);
        String nextEmail = request.email().trim().toLowerCase(Locale.ROOT);

        if (request.departmentId() != null && !request.departmentId().isBlank()) {
            departmentService.getOrThrow(request.departmentId());
        }

        if (!existing.getEmployeeId().equals(nextEmployeeId)
                && employeeRepository.existsByEmployeeId(nextEmployeeId)) {
            throw ApiException.conflict("Employee ID already exists: " + nextEmployeeId);
        }
        if (!existing.getEmail().equalsIgnoreCase(nextEmail)
                && employeeRepository.existsByEmailIgnoreCase(nextEmail)) {
            throw ApiException.conflict("Email already exists: " + nextEmail);
        }

        existing.setEmployeeId(nextEmployeeId);
        existing.setFullName(request.fullName().trim());
        existing.setEmail(nextEmail);
        existing.setPhone(request.phone());
        existing.setProfilePhotoUrl(request.profilePhotoUrl());
        existing.setDepartmentId((request.departmentId() == null || request.departmentId().isBlank()) ? null : request.departmentId());
        if (request.designation() != null && !request.designation().isBlank()) {
            existing.setDesignation(request.designation().trim());
        }
        existing.setJoiningDate(request.joiningDate());
        existing.setEmploymentType(request.employmentType());
        existing.setReportingManagerId(request.reportingManagerId());
        if (request.employmentStatus() != null) {
            existing.setEmploymentStatus(request.employmentStatus());
        }
        existing.setEmergencyContact(request.emergencyContact());
        existing.setAddress(request.address());
        existing.setUpdatedAt(Instant.now());

        return EmployeeResponse.from(employeeRepository.save(existing));
    }

    public void delete(String id) {
        Employee existing = getOrThrow(id);
        employeeRepository.delete(existing);
    }

    public EmployeeResponse assignDepartment(String id, String departmentId, UserPrincipal actor) {
        Employee existing = getOrThrow(id);
        String nextDept = (departmentId == null || departmentId.isBlank()) ? null : departmentId.trim();
        if (nextDept != null) {
            departmentService.getOrThrow(nextDept);
        }
        existing.setDepartmentId(nextDept);
        existing.setUpdatedAt(Instant.now());
        Employee saved = employeeRepository.save(existing);
        auditService.record(actor, "EMPLOYEE_UPDATED", "employees", saved.getId(),
                Map.of("summary", "Updated department for " + saved.getFullName() + " (" + saved.getEmployeeId() + ")"));
        return EmployeeResponse.from(saved);
    }

    public Employee getOrThrow(String id) {
        return employeeRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Employee not found: " + id));
    }
}
