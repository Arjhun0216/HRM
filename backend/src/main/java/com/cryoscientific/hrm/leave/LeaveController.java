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
import com.cryoscientific.hrm.notification.PushNotificationService;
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
    private final PushNotificationService pushNotificationService;

    public record ApplyLeaveRequest(
            @NotNull LeaveRequest.LeaveType leaveType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank String reason,
            LeaveRequest.DurationType durationType,
            String halfDayStartTime,
            String halfDayEndTime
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
        LeaveRequest.DurationType durationType = req.durationType() != null
                ? req.durationType()
                : LeaveRequest.DurationType.FULL_DAY;
        LocalDate effectiveStart = req.startDate();
        LocalDate effectiveEnd = durationType == LeaveRequest.DurationType.HALF_DAY ? effectiveStart : req.endDate();
        String halfStart = null;
        String halfEnd = null;
        double days;

        if (durationType == LeaveRequest.DurationType.HALF_DAY) {
            if (req.halfDayStartTime() == null || req.halfDayStartTime().isBlank()
                    || req.halfDayEndTime() == null || req.halfDayEndTime().isBlank()) {
                throw ApiException.badRequest("Please specify start and end time for a half-day leave.");
            }
            halfStart = req.halfDayStartTime().trim();
            halfEnd = req.halfDayEndTime().trim();
            if (halfEnd.compareTo(halfStart) <= 0) {
                throw ApiException.badRequest("Half-day end time must be after start time.");
            }
            days = 0.5;
        } else {
            if (effectiveEnd.isBefore(effectiveStart)) {
                throw ApiException.badRequest("End date cannot be before start date.");
            }
            days = ChronoUnit.DAYS.between(effectiveStart, effectiveEnd) + 1;
        }

        Employee emp = employeeRepository.findByEmployeeId(empId)
                .orElseThrow(() -> ApiException.notFound("Employee profile not found: " + empId));

        List<LeaveRequest> existing = leaveRequestRepository.findByInternalEmployeeIdOrderByCreatedAtDesc(empId);
        Map<String, Object> summary = LeavePolicy.computeSummary(emp, existing, effectiveStart);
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

        boolean requesterIsTeamLead = isTeamLeadEmployee(empId);
        LeaveRequest.Status initialStatus = requesterIsTeamLead
                ? LeaveRequest.Status.PENDING_MANAGER
                : LeaveRequest.Status.PENDING;

        Instant now = Instant.now();
        LeaveRequest saved = leaveRequestRepository.save(LeaveRequest.builder()
                .internalEmployeeId(empId)
                .leaveType(req.leaveType())
                .startDate(effectiveStart)
                .endDate(effectiveEnd)
                .totalDays(days)
                .durationType(durationType)
                .halfDayStartTime(halfStart)
                .halfDayEndTime(halfEnd)
                .reason(req.reason().trim())
                .status(initialStatus)
                .createdAt(now)
                .updatedAt(now)
                .build());

        auditService.record(principal, "LEAVE_APPLIED", "leave_requests", saved.getId(),
                Map.of("leaveType", req.leaveType().name(), "days", days, "durationType", durationType.name()));
        pushNotificationService.notifyNewLeaveRequest(emp, saved, requesterIsTeamLead);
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

        boolean isManagerOrAdmin = actor != null && (actor.role() == Role.HR_ADMIN || actor.role() == Role.MANAGER);

        if (!isManagerOrAdmin) {
            boolean isSelf = actor != null
                    && actor.employeeId() != null
                    && !actor.employeeId().isBlank()
                    && actor.employeeId().equalsIgnoreCase(empId);
            if (isSelf || isTeamLeadEmployee(empId)) {
                throw ApiException.forbidden("Only a Manager or Admin can modify granted leave quotas for Team Leaders.");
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
        boolean isManagerOrAdmin = actor != null && (actor.role() == Role.HR_ADMIN || actor.role() == Role.MANAGER);
        boolean requesterIsTeamLead = isTeamLeadEmployee(lr.getInternalEmployeeId());
        String note = (req != null && req.reviewNote() != null && !req.reviewNote().isBlank())
                ? req.reviewNote().trim()
                : null;
        Instant now = Instant.now();

        if (!isManagerOrAdmin) {
            boolean isSelf = actor != null
                    && actor.employeeId() != null
                    && !actor.employeeId().isBlank()
                    && actor.employeeId().equalsIgnoreCase(lr.getInternalEmployeeId());
            if (isSelf || requesterIsTeamLead) {
                throw ApiException.forbidden("Team Leader leave requests can only be approved or rejected by a Manager or Admin.");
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
                throw ApiException.badRequest("Team Leader can only review requests awaiting Step 1 approval.");
            }

            if (decision == LeaveRequest.Status.APPROVED) {
                // Step 1 complete -> advance to Manager / Admin final approval
                lr.setStatus(LeaveRequest.Status.PENDING_MANAGER);
                lr.setTeamLeadApprovedByEmail(actor.email());
                lr.setTeamLeadApprovedAt(now);
                lr.setTeamLeadNote(note);
                lr.setReviewedByEmail(actor.email());
                lr.setReviewedAt(now);
                lr.setReviewNote(note);
                lr.setUpdatedAt(now);
                LeaveRequest saved = leaveRequestRepository.save(lr);

                auditService.record(actor, "LEAVE_TL_APPROVED", "leave_requests", saved.getId(),
                        Map.of("employeeId", lr.getInternalEmployeeId(), "days", lr.getTotalDays()));
                Employee requester = employeeRepository.findByEmployeeId(saved.getInternalEmployeeId()).orElse(null);
                pushNotificationService.notifyTeamLeadStepApproved(saved, requester, requesterIsTeamLead);
                return saved;
            }
        } else {
            if (lr.getStatus() != LeaveRequest.Status.PENDING && lr.getStatus() != LeaveRequest.Status.PENDING_MANAGER) {
                throw ApiException.badRequest("Only PENDING or AWAITING MANAGER leave requests can be reviewed.");
            }
        }

        // Final decision (APPROVED by Manager/Admin, or REJECTED by Team Lead/Manager/Admin)
        lr.setStatus(decision);
        if (isManagerOrAdmin && decision == LeaveRequest.Status.APPROVED) {
            lr.setManagerApprovedByEmail(actor.email());
            lr.setManagerApprovedAt(now);
            lr.setManagerNote(note);
        } else if (!isManagerOrAdmin && decision == LeaveRequest.Status.REJECTED) {
            lr.setTeamLeadApprovedByEmail(actor.email());
            lr.setTeamLeadApprovedAt(now);
            lr.setTeamLeadNote(note);
        }
        lr.setReviewedByEmail(actor.email());
        lr.setReviewedAt(now);
        lr.setReviewNote(note);
        lr.setUpdatedAt(now);
        LeaveRequest saved = leaveRequestRepository.save(lr);

        // Immediately sync daily attendance when an OD (On Duty) or leave request receives final approval
        if (decision == LeaveRequest.Status.APPROVED && saved.getStartDate() != null && saved.getEndDate() != null) {
            for (LocalDate d = saved.getStartDate(); !d.isAfter(saved.getEndDate()); d = d.plusDays(1)) {
                attendanceService.processDateForEmployee(saved.getInternalEmployeeId(), d);
            }
        }

        auditService.record(actor, "LEAVE_" + decision.name(), "leave_requests", saved.getId(),
                Map.of("employeeId", lr.getInternalEmployeeId(), "days", lr.getTotalDays()));
        pushNotificationService.notifyLeaveDecision(saved, requesterIsTeamLead);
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
