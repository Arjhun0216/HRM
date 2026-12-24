package com.cryoscientific.hrm.leave;

import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final DepartmentService departmentService;
    private final AttendanceService attendanceService;
    private final AuditService auditService;

    public record ApplyLeaveRequest(
            @NotNull LeaveRequest.LeaveType leaveType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank String reason
    ) {}

    public record ReviewRequest(String reviewNote) {}

    public record UpdateLeaveQuotaRequest(
            @DecimalMin("0.0") Double casualMonthlyQuota,
            @DecimalMin("0.0") Double sickYearlyQuota,
            @DecimalMin("0.0") Double wfhWeeklyQuota
    ) {}

    // --- Employee self-service (/api/me/**) ---

    @PostMapping("/api/me/leaves")
    public ResponseEntity<LeaveRequest> apply(@AuthenticationPrincipal UserPrincipal principal,
                                              @Valid @RequestBody ApplyLeaveRequest req) {
        String empId = requireEmployeeId(principal);
        if (req.endDate().isBefore(req.startDate())) {
            throw ApiException.badRequest("End date cannot be before start date.");
        }
        Employee emp = employeeRepository.findByEmployeeId(empId)
                .orElseThrow(() -> ApiException.notFound("Employee profile not found: " + empId));

        double days = ChronoUnit.DAYS.between(req.startDate(), req.endDate()) + 1;
        List<LeaveRequest> existing = leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(empId);
        Map<String, Object> summary = LeavePolicy.computeSummary(emp, existing, req.startDate());
        boolean wfhEligible = Boolean.TRUE.equals(summary.get("wfhEligible"));

        if (req.leaveType() == LeaveRequest.LeaveType.WFH && !wfhEligible) {
            throw ApiException.badRequest("Work From Home (WFH) is not eligible for Trainee / Intern accounts.");
        }

        // Validate against monthly quota (CASUAL 2/month), Mar–Feb yearly quota (SICK 10/year), or Mon–Sun weekly quota (WFH 2/week)
        if (req.leaveType() == LeaveRequest.LeaveType.CASUAL
                || req.leaveType() == LeaveRequest.LeaveType.SICK
                || req.leaveType() == LeaveRequest.LeaveType.WFH) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> balances = (List<Map<String, Object>>) summary.get("balances");
            Map<String, Object> row = balances.stream()
                    .filter(b -> req.leaveType().name().equals(b.get("leaveType")))
                    .findFirst().orElse(null);
            if (row != null) {
                double available = ((Number) row.get("available")).doubleValue();
                if (days > available) {
                    String cycleLabel = req.leaveType() == LeaveRequest.LeaveType.WFH
                            ? "this week (Mon–Sun)"
                            : req.leaveType() == LeaveRequest.LeaveType.CASUAL
                                    ? summary.get("monthLabel") + " (2/month)"
                                    : "leave year " + summary.get("leaveYearLabel") + " (Mar–Feb)";
                    throw ApiException.badRequest(
                            "Insufficient " + row.get("label") + " balance for " + cycleLabel
                                    + ". Available: " + available + " day(s), requested: " + days + " day(s).");
                }
            }
        }

        Instant now = Instant.now();
        LeaveRequest saved = leaveRequestRepository.save(LeaveRequest.builder()
                .internalEmployeeId(empId)
                .leaveType(req.leaveType())
                .startDate(req.startDate())
                .endDate(req.endDate())
                .totalDays(days)
                .reason(req.reason().trim())
                .status(LeaveRequest.Status.PENDING)
                .createdAt(now)
                .updatedAt(now)
                .build());

        auditService.record(principal, "LEAVE_APPLIED", "leave_requests", saved.getId(),
                Map.of("leaveType", req.leaveType().name(), "days", days));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/api/me/leaves")
    public List<LeaveRequest> myLeaves(@AuthenticationPrincipal UserPrincipal principal) {
        return leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(requireEmployeeId(principal));
    }

    @GetMapping("/api/me/leave-summary")
    public Map<String, Object> mySummary(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam(required = false) LocalDate date) {
        String empId = requireEmployeeId(principal);
        Employee emp = employeeRepository.findByEmployeeId(empId)
                .orElseThrow(() -> ApiException.notFound("Employee profile not found: " + empId));
        LocalDate ref = date != null ? date : LocalDate.now();
        List<LeaveRequest> reqs = leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(empId);
        return LeavePolicy.computeSummary(emp, reqs, ref);
    }

    @GetMapping("/api/me/leave-balances")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> myBalances(@AuthenticationPrincipal UserPrincipal principal) {
        Map<String, Object> summary = mySummary(principal, null);
        return (List<Map<String, Object>>) summary.get("balances");
    }

    // --- Manager & Team Leader endpoints (/api/leaves/**) ---

    @GetMapping("/api/leaves")
    public List<LeaveRequest> listAll(@RequestParam(required = false) LeaveRequest.Status status,
                                      @AuthenticationPrincipal UserPrincipal actor) {
        List<LeaveRequest> all = status != null
                ? leaveRequestRepository.findByStatusOrderByCreatedAtDesc(status)
                : leaveRequestRepository.findAllByOrderByCreatedAtDesc();
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isEmpty()) {
            return all;
        }
        Set<String> allowedDepts = scoped.get();
        Set<String> allowedEmpIds = employeeRepository.findAll().stream()
                .filter(e -> e.getDepartmentId() != null && allowedDepts.contains(e.getDepartmentId()))
                .map(Employee::getEmployeeId)
                .collect(Collectors.toSet());
        return all.stream()
                .filter(lr -> allowedEmpIds.contains(lr.getInternalEmployeeId()))
                .toList();
    }

    /**
     * Returns policy-based leave summary for any employee (used by Team Leader & Manager when inspecting a leave request).
     */
    @GetMapping("/api/leaves/employee-summary/{employeeId}")
    public Map<String, Object> employeeSummary(@PathVariable String employeeId,
                                               @RequestParam(required = false) LocalDate date,
                                               @RequestParam(required = false) String excludeRequestId,
                                               @AuthenticationPrincipal UserPrincipal actor) {
        String empId = employeeId.trim().toUpperCase(Locale.ROOT);
        Employee emp = employeeRepository.findByEmployeeId(empId)
                .orElseThrow(() -> ApiException.notFound("Employee not found: " + empId));

        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isPresent() && (emp.getDepartmentId() == null || !scoped.get().contains(emp.getDepartmentId()))) {
            throw ApiException.forbidden("You can only view leave balances for employees in your department.");
        }

        LocalDate ref = date != null ? date : LocalDate.now();
        List<LeaveRequest> reqs = leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(empId);
        // When an approver inspects a specific request, exclude that request so they see available leave BEFORE approving it
        if (excludeRequestId != null && !excludeRequestId.isBlank()) {
            String ex = excludeRequestId.trim();
            reqs = reqs.stream().filter(lr -> !ex.equals(lr.getId())).toList();
        }
        Map<String, Object> summary = LeavePolicy.computeSummary(emp, reqs, ref);
        summary.put("employeeId", emp.getEmployeeId());
        summary.put("fullName", emp.getFullName());
        return summary;
    }

    @PutMapping("/api/leaves/employee-quota/{employeeId}")
    public Map<String, Object> updateEmployeeQuota(@PathVariable String employeeId,
                                                   @Valid @RequestBody UpdateLeaveQuotaRequest req,
                                                   @AuthenticationPrincipal UserPrincipal actor) {
        String empId = employeeId.trim().toUpperCase(Locale.ROOT);
        Employee emp = employeeRepository.findByEmployeeId(empId)
                .orElseThrow(() -> ApiException.notFound("Employee not found: " + empId));

        if (actor == null || actor.role() != Role.HR_ADMIN) {
            boolean isSelf = actor != null
                    && actor.employeeId() != null
                    && !actor.employeeId().isBlank()
                    && actor.employeeId().equalsIgnoreCase(empId);
            if (isSelf || isTeamLeadEmployee(empId)) {
                throw ApiException.forbidden("Only the Admin can modify granted leave quotas for Team Leaders.");
            }
            Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
            if (scoped.isPresent() && (emp.getDepartmentId() == null || !scoped.get().contains(emp.getDepartmentId()))) {
                throw ApiException.forbidden("You can only modify granted leaves for members of your department.");
            }
        }

        emp.setCasualMonthlyQuota(req.casualMonthlyQuota());
        emp.setSickYearlyQuota(req.sickYearlyQuota());
        emp.setWfhWeeklyQuota(req.wfhWeeklyQuota());
        emp.setUpdatedAt(Instant.now());
        employeeRepository.save(emp);

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("employeeId", empId);
        auditDetails.put("casualMonthlyQuota", req.casualMonthlyQuota());
        auditDetails.put("sickYearlyQuota", req.sickYearlyQuota());
        auditDetails.put("wfhWeeklyQuota", req.wfhWeeklyQuota());
        auditService.record(actor, "LEAVE_QUOTA_UPDATED", "employees", empId, auditDetails);

        List<LeaveRequest> reqs = leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(empId);
        Map<String, Object> summary = LeavePolicy.computeSummary(emp, reqs, LocalDate.now());
        summary.put("employeeId", emp.getEmployeeId());
        summary.put("fullName", emp.getFullName());
        return summary;
    }

    @PostMapping("/api/leaves/{id}/approve")
    public LeaveRequest approve(@PathVariable String id,
                                @RequestBody(required = false) ReviewRequest req,
                                @AuthenticationPrincipal UserPrincipal actor) {
        return review(id, LeaveRequest.Status.APPROVED, req, actor);
    }

    @PostMapping("/api/leaves/{id}/reject")
    public LeaveRequest reject(@PathVariable String id,
                               @RequestBody(required = false) ReviewRequest req,
                               @AuthenticationPrincipal UserPrincipal actor) {
        return review(id, LeaveRequest.Status.REJECTED, req, actor);
    }

    private LeaveRequest review(String id, LeaveRequest.Status decision, ReviewRequest req, UserPrincipal actor) {
        LeaveRequest lr = leaveRequestRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Leave request not found: " + id));
        if (actor == null || actor.role() != Role.HR_ADMIN) {
            boolean isSelf = actor != null
                    && actor.employeeId() != null
                    && !actor.employeeId().isBlank()
                    && actor.employeeId().equalsIgnoreCase(lr.getInternalEmployeeId());
            if (isSelf || isTeamLeadEmployee(lr.getInternalEmployeeId())) {
                throw ApiException.forbidden("Team Leader leave requests can only be approved or rejected by the Admin.");
            }
        }
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isPresent()) {
            String empDept = employeeRepository.findByEmployeeId(lr.getInternalEmployeeId())
                    .map(Employee::getDepartmentId)
                    .orElse(null);
            if (empDept == null || !scoped.get().contains(empDept)) {
                throw ApiException.forbidden("You can only review leave requests in your department.");
            }
        }
        if (lr.getStatus() != LeaveRequest.Status.PENDING) {
            throw ApiException.badRequest("Only PENDING leave requests can be reviewed.");
        }

        lr.setStatus(decision);
        lr.setReviewedByEmail(actor.email());
        lr.setReviewedAt(Instant.now());
        lr.setReviewNote(req != null ? req.reviewNote() : null);
        lr.setUpdatedAt(Instant.now());
        LeaveRequest saved = leaveRequestRepository.save(lr);

        // Immediately sync daily attendance when an OD (On Duty) or leave request is approved
        if (decision == LeaveRequest.Status.APPROVED && saved.getStartDate() != null && saved.getEndDate() != null) {
            for (LocalDate d = saved.getStartDate(); !d.isAfter(saved.getEndDate()); d = d.plusDays(1)) {
                attendanceService.processDateForEmployee(saved.getInternalEmployeeId(), d);
            }
        }

        auditService.record(actor, "LEAVE_" + decision.name(), "leave_requests", saved.getId(),
                Map.of("employeeId", lr.getInternalEmployeeId(), "days", lr.getTotalDays()));
        return saved;
    }

    private boolean isTeamLeadEmployee(String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            return false;
        }
        String normalized = employeeId.trim().toUpperCase(Locale.ROOT);
        boolean isHeadInDept = departmentRepository.existsByHeadEmployeeId(normalized);
        boolean hasDeptHeadRole = userRepository.findByEmployeeId(normalized)
                .map(u -> u.getRole() == Role.DEPARTMENT_HEAD)
                .orElse(false);
        return isHeadInDept || hasDeptHeadRole;
    }

    private String requireEmployeeId(UserPrincipal principal) {
        if (principal.employeeId() == null || principal.employeeId().isBlank()) {
            throw ApiException.badRequest("No employee profile is linked to this account.");
        }
        return principal.employeeId();
    }
}
