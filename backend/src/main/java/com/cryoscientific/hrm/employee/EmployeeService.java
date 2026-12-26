package com.cryoscientific.hrm.employee;

import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.User;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.biometric.AttendanceLog;
import com.cryoscientific.hrm.biometric.AttendanceLogRepository;
import com.cryoscientific.hrm.biometric.DeviceUser;
import com.cryoscientific.hrm.biometric.DeviceUserRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.department.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentService departmentService;
    private final DepartmentRepository departmentRepository;
    private final DeviceUserRepository deviceUserRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final AttendanceService attendanceService;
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

        String managerEmpId = normalizeAndValidateManager(request.reportingManagerId(), employeeId);

        Instant now = Instant.now();
        Employee employee = Employee.builder()
                .employeeId(employeeId)
                .fullName(request.fullName().trim())
                .email(email)
                .phone(request.phone())
                .profilePhotoUrl(request.profilePhotoUrl())
                .departmentId((request.departmentId() == null || request.departmentId().isBlank()) ? null : request.departmentId())
                .designation((request.designation() == null || request.designation().isBlank()) ? "Staff" : request.designation().trim())
                .joiningDate(request.joiningDate() != null ? request.joiningDate() : java.time.LocalDate.now())
                .employmentType(request.employmentType() != null ? request.employmentType() : EmploymentType.FULL_TIME)
                .reportingManagerId(managerEmpId)
                .employmentStatus(request.employmentStatus() != null
                        ? request.employmentStatus()
                        : EmploymentStatus.ACTIVE)
                .emergencyContact(request.emergencyContact())
                .address(request.address())
                .bankDetails(normalizeBankDetails(request.bankDetails()))
                .createdAt(now)
                .updatedAt(now)
                .build();

        Employee saved = employeeRepository.save(employee);

        if (managerEmpId != null) {
            promoteToManager(managerEmpId);
        }

        // Link selected available (unlinked) machine ID if provided and reconcile historical punches
        if (request.machineUserRecordId() != null && !request.machineUserRecordId().isBlank()) {
            linkMachineUser(request.machineUserRecordId().trim(), saved.getEmployeeId(), actor, now);
        }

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
        return findAllForActor(departmentId, null);
    }

    public List<EmployeeResponse> findAllForActor(String departmentId, UserPrincipal actor) {
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        List<Employee> employees = (departmentId != null && !departmentId.isBlank())
                ? employeeRepository.findByDepartmentId(departmentId.trim())
                : employeeRepository.findAll();
        if (scoped.isPresent()) {
            Set<String> allowed = scoped.get();
            employees = employees.stream()
                    .filter(e -> e.getDepartmentId() != null && allowed.contains(e.getDepartmentId()))
                    .toList();
        }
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
        if (request.joiningDate() != null) {
            existing.setJoiningDate(request.joiningDate());
        }
        if (request.employmentType() != null) {
            existing.setEmploymentType(request.employmentType());
        }
        if (request.reportingManagerId() != null) {
            String managerEmpId = normalizeAndValidateManager(request.reportingManagerId(), nextEmployeeId);
            existing.setReportingManagerId(managerEmpId);
            if (managerEmpId != null) {
                promoteToManager(managerEmpId);
            }
        }
        if (request.employmentStatus() != null) {
            existing.setEmploymentStatus(request.employmentStatus());
        }
        existing.setEmergencyContact(request.emergencyContact());
        existing.setAddress(request.address());
        existing.setBankDetails(normalizeBankDetails(request.bankDetails()));
        existing.setUpdatedAt(Instant.now());

        Employee saved = employeeRepository.save(existing);
        if (request.machineUserRecordId() != null && !request.machineUserRecordId().isBlank()) {
            linkMachineUser(request.machineUserRecordId().trim(), saved.getEmployeeId(), null, Instant.now());
        }
        return EmployeeResponse.from(saved);
    }

    public void delete(String id) {
        delete(id, null);
    }

    public void delete(String id, UserPrincipal actor) {
        Employee existing = getOrThrow(id);
        String empId = existing.getEmployeeId();

        // Remove linked login account (never delete an HR_ADMIN accidentally via employee delete)
        userRepository.findByEmployeeId(empId).ifPresent(user -> {
            if (user.getRole() != Role.HR_ADMIN) {
                userRepository.delete(user);
            }
        });

        // Unlink any biometric machine user records so they can be re-imported or remapped cleanly
        for (DeviceUser du : deviceUserRepository.findByInternalEmployeeId(empId)) {
            du.setInternalEmployeeId(null);
            du.setLinkStatus(DeviceUser.LinkStatus.UNLINKED);
            du.setMappedBy(null);
            du.setMappedAt(null);
            du.setUpdatedAt(Instant.now());
            deviceUserRepository.save(du);
        }

        // Clear department head assignment if this employee led any department
        for (Department dept : departmentRepository.findByHeadEmployeeId(empId)) {
            dept.setHeadEmployeeId(null);
            dept.setUpdatedAt(Instant.now());
            departmentRepository.save(dept);
        }

        employeeRepository.delete(existing);
        auditService.record(actor, "EMPLOYEE_DELETED", "employees", id,
                Map.of("summary", "Deleted employee " + existing.getFullName() + " (" + empId + ") and unlinked login/terminal records",
                        "employeeId", empId));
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

    private String normalizeAndValidateManager(String rawManagerId, String selfEmployeeId) {
        if (rawManagerId == null || rawManagerId.isBlank()) {
            return null;
        }
        String managerId = rawManagerId.trim().toUpperCase(Locale.ROOT);
        if (managerId.equals(selfEmployeeId)) {
            throw ApiException.badRequest("An employee cannot be assigned as their own manager.");
        }
        if (!employeeRepository.existsByEmployeeId(managerId)) {
            throw ApiException.badRequest("No employee found with Manager ID: " + managerId);
        }
        return managerId;
    }

    private void promoteToManager(String managerEmployeeId) {
        userRepository.findByEmployeeId(managerEmployeeId).ifPresent(user -> {
            if (user.getRole() == Role.EMPLOYEE) {
                user.setRole(Role.MANAGER);
                userRepository.save(user);
            }
        });
    }

    private BankDetails normalizeBankDetails(BankDetails raw) {
        if (raw == null) {
            return null;
        }
        String acc = raw.getAccountNumber() == null ? "" : raw.getAccountNumber().trim();
        String bank = raw.getBankName() == null ? "" : raw.getBankName().trim();
        String branch = raw.getBranchName() == null ? "" : raw.getBranchName().trim();
        String ifsc = raw.getIfscCode() == null ? "" : raw.getIfscCode().trim().toUpperCase(Locale.ROOT);
        if (acc.isEmpty() && bank.isEmpty() && branch.isEmpty() && ifsc.isEmpty()) {
            return null;
        }
        return BankDetails.builder()
                .accountNumber(acc)
                .bankName(bank)
                .branchName(branch)
                .ifscCode(ifsc)
                .build();
    }

    private void linkMachineUser(String deviceUserRecordId, String employeeId, UserPrincipal actor, Instant now) {
        DeviceUser du = deviceUserRepository.findById(deviceUserRecordId)
                .orElseThrow(() -> ApiException.notFound("Selected machine user not found: " + deviceUserRecordId));
        if (du.getLinkStatus() == DeviceUser.LinkStatus.LINKED
                && du.getInternalEmployeeId() != null
                && !du.getInternalEmployeeId().equals(employeeId)) {
            throw ApiException.conflict("Machine ID " + du.getDeviceUserId() + " is already linked to " + du.getInternalEmployeeId());
        }
        du.setInternalEmployeeId(employeeId);
        du.setLinkStatus(DeviceUser.LinkStatus.LINKED);
        du.setMappedBy(actor != null ? actor.email() : "HR_ADMIN");
        du.setMappedAt(now);
        du.setUpdatedAt(now);
        deviceUserRepository.save(du);

        int reconciled = 0;
        for (AttendanceLog logEntry : attendanceLogRepository
                .findByDeviceSerialNumberAndDeviceUserId(du.getDeviceSerialNumber(), du.getDeviceUserId())) {
            if (logEntry.getInternalEmployeeId() == null || logEntry.getInternalEmployeeId().isBlank()) {
                logEntry.setInternalEmployeeId(employeeId);
                attendanceLogRepository.save(logEntry);
                reconciled++;
            }
        }
        if (reconciled > 0) {
            attendanceService.processDateForEmployee(employeeId, java.time.LocalDate.now(attendanceService.getOrgZone()));
        }
        auditService.record(actor, "DEVICE_USER_MAPPED", "device_users", du.getId(),
                Map.of("summary", "Linked Machine ID " + du.getDeviceUserId() + " to " + employeeId,
                        "deviceUserId", du.getDeviceUserId(),
                        "employeeId", employeeId,
                        "reconciledLogs", reconciled));
    }
}
