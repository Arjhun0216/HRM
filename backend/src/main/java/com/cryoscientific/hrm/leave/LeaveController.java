package com.cryoscientific.hrm.leave;

import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentService departmentService;
    private final AuditService auditService;

    public record ApplyLeaveRequest(
            @NotNull LeaveRequest.LeaveType leaveType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank String reason
    ) {}

    public record ReviewRequest(String reviewNote) {}

    public record AllocateBalanceRequest(
            @NotBlank String internalEmployeeId,
            @Min(2020) int year,
            @NotNull LeaveRequest.LeaveType leaveType,
            @Min(0) double allocatedDays
    ) {}

    // --- Employee self-service (/api/me/**) ---

    @PostMapping("/api/me/leaves")
    public ResponseEntity<LeaveRequest> apply(@AuthenticationPrincipal UserPrincipal principal,
                                              @Valid @RequestBody ApplyLeaveRequest req) {
        String empId = requireEmployeeId(principal);
        if (req.endDate().isBefore(req.startDate())) {
            throw ApiException.badRequest("End date cannot be before start date.");
        }
        double days = ChronoUnit.DAYS.between(req.startDate(), req.endDate()) + 1;
        int year = req.startDate().getYear();

        leaveBalanceRepository.findByInternalEmployeeIdAndYearAndLeaveType(empId, year, req.leaveType())
                .ifPresent(bal -> {
                    double available = bal.getAllocatedDays() - bal.getUsedDays() - bal.getPendingDays();
                    if (req.leaveType() != LeaveRequest.LeaveType.UNPAID && days > available) {
                        throw ApiException.badRequest(
                                "Insufficient " + req.leaveType() + " balance. Available: " + available + " day(s).");
                    }
                    bal.setPendingDays(bal.getPendingDays() + days);
                    bal.setUpdatedAt(Instant.now());
                    leaveBalanceRepository.save(bal);
                });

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

    @GetMapping("/api/me/leave-balances")
    public List<LeaveBalance> myBalances(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam(required = false) Integer year) {
        int targetYear = year != null ? year : LocalDate.now().getYear();
        return leaveBalanceRepository.findByInternalEmployeeIdAndYear(requireEmployeeId(principal), targetYear);
    }

    // --- HR_ADMIN endpoints (/api/leaves/**) ---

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

    @PostMapping("/api/leaves/balances")
    public LeaveBalance allocateBalance(@Valid @RequestBody AllocateBalanceRequest req,
                                        @AuthenticationPrincipal UserPrincipal actor) {
        String empId = req.internalEmployeeId().trim().toUpperCase(Locale.ROOT);
        if (!employeeRepository.existsByEmployeeId(empId)) {
            throw ApiException.badRequest("Employee not found: " + empId);
        }
        LeaveBalance bal = leaveBalanceRepository
                .findByInternalEmployeeIdAndYearAndLeaveType(empId, req.year(), req.leaveType())
                .orElse(LeaveBalance.builder()
                        .internalEmployeeId(empId)
                        .year(req.year())
                        .leaveType(req.leaveType())
                        .usedDays(0)
                        .pendingDays(0)
                        .build());
        bal.setAllocatedDays(req.allocatedDays());
        bal.setUpdatedAt(Instant.now());
        LeaveBalance saved = leaveBalanceRepository.save(bal);
        auditService.record(actor, "LEAVE_BALANCE_ALLOCATED", "leave_balances", saved.getId(),
                Map.of("employeeId", empId, "year", req.year(), "allocated", req.allocatedDays()));
        return saved;
    }

    private LeaveRequest review(String id, LeaveRequest.Status decision, ReviewRequest req, UserPrincipal actor) {
        LeaveRequest lr = leaveRequestRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Leave request not found: " + id));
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

        int year = lr.getStartDate().getYear();
        leaveBalanceRepository.findByInternalEmployeeIdAndYearAndLeaveType(
                lr.getInternalEmployeeId(), year, lr.getLeaveType()
        ).ifPresent(bal -> {
            bal.setPendingDays(Math.max(0, bal.getPendingDays() - lr.getTotalDays()));
            if (decision == LeaveRequest.Status.APPROVED) {
                bal.setUsedDays(bal.getUsedDays() + lr.getTotalDays());
            }
            bal.setUpdatedAt(Instant.now());
            leaveBalanceRepository.save(bal);
        });

        lr.setStatus(decision);
        lr.setReviewedByEmail(actor.email());
        lr.setReviewedAt(Instant.now());
        lr.setReviewNote(req != null ? req.reviewNote() : null);
        lr.setUpdatedAt(Instant.now());
        LeaveRequest saved = leaveRequestRepository.save(lr);

        auditService.record(actor, "LEAVE_" + decision.name(), "leave_requests", saved.getId(),
                Map.of("employeeId", lr.getInternalEmployeeId(), "days", lr.getTotalDays()));
        return saved;
    }

    private String requireEmployeeId(UserPrincipal principal) {
        if (principal.employeeId() == null || principal.employeeId().isBlank()) {
            throw ApiException.badRequest("No employee profile is linked to this account.");
        }
        return principal.employeeId();
    }
}
