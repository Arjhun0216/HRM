package com.cryoscientific.hrm.attendance;

import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final DepartmentService departmentService;
    private final EmployeeRepository employeeRepository;

    public record OverrideRequest(
            @NotNull AttendanceDaily.Status status,
            Instant firstCheckIn,
            Instant lastCheckOut,
            @NotBlank String note
    ) {}

    // --- HR_ADMIN ---

    @PostMapping("/api/attendance/process")
    public List<AttendanceDaily> process(@RequestParam(required = false) LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now(attendanceService.getOrgZone());
        return attendanceService.processDate(target);
    }

    @GetMapping("/api/attendance/daily")
    public List<AttendanceDaily> dailyForOrg(@RequestParam(required = false) LocalDate date,
                                             @AuthenticationPrincipal UserPrincipal actor) {
        LocalDate target = date != null ? date : LocalDate.now(attendanceService.getOrgZone());
        boolean isToday = target.equals(LocalDate.now(attendanceService.getOrgZone()));
        Instant now = Instant.now();
        List<AttendanceDaily> all = attendanceDailyRepository.findByDate(target);
        // Auto-repair stale today records created by older punch/break logic (respects manualOverride)
        if (isToday) {
            boolean refreshed = false;
            for (AttendanceDaily rec : all) {
                boolean looksStale = !rec.isManualOverride()
                        && rec.getFirstCheckIn() != null
                        && rec.getLastCheckOut() != null
                        && (rec.getPunchCount() % 2 == 1
                            || rec.getBreaks() == null
                            || rec.getBreaks().isEmpty()
                            || (rec.getStatus() == AttendanceDaily.Status.HALF_DAY && rec.getLateMinutes() == 0));
                if (looksStale) {
                    attendanceService.processDateForEmployee(rec.getInternalEmployeeId(), target);
                    refreshed = true;
                }
            }
            if (refreshed) {
                all = attendanceDailyRepository.findByDate(target);
            }
        }
        // Compute live net hours for employees currently logged in today (no logout punch yet)
        if (isToday) {
            for (AttendanceDaily rec : all) {
                if (rec.getFirstCheckIn() != null && rec.getLastCheckOut() == null && rec.getTotalWorkMinutes() <= 0) {
                    long live = java.time.Duration.between(rec.getFirstCheckIn(), now).toMinutes() - rec.getTotalBreakMinutes();
                    rec.setTotalWorkMinutes(Math.max(0, live));
                }
            }
        }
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
                .filter(d -> allowedEmpIds.contains(d.getInternalEmployeeId()))
                .toList();
    }

    @PostMapping("/api/attendance/daily/{id}/override")
    public AttendanceDaily override(@PathVariable String id,
                                    @Valid @RequestBody OverrideRequest req,
                                    @AuthenticationPrincipal UserPrincipal actor) {
        return attendanceService.overrideDaily(
                id, req.status(), req.firstCheckIn(), req.lastCheckOut(), req.note(), actor);
    }

    // --- EMPLOYEE Self-Service (always derived from JWT principal!) ---

    @GetMapping("/api/me/attendance/daily")
    public Map<String, Object> myToday(@AuthenticationPrincipal UserPrincipal principal,
                                       @RequestParam(required = false) LocalDate date) {
        String empId = requireEmployeeId(principal);
        LocalDate target = date != null ? date : LocalDate.now(attendanceService.getOrgZone());
        return attendanceDailyRepository.findByInternalEmployeeIdAndDate(empId, target)
                .map(d -> {
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("date", d.getDate());
                    res.put("record", d);
                    return res;
                })
                .orElseGet(() -> {
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("date", target);
                    res.put("record", null);
                    return res;
                });
    }

    @GetMapping("/api/me/attendance/monthly")
    public Map<String, Object> myMonthly(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam(required = false) Integer year,
                                         @RequestParam(required = false) Integer month) {
        String empId = requireEmployeeId(principal);
        LocalDate now = LocalDate.now(attendanceService.getOrgZone());
        YearMonth ym = YearMonth.of(year != null ? year : now.getYear(), month != null ? month : now.getMonthValue());
        List<AttendanceDaily> rows = attendanceDailyRepository
                .findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(empId, ym.atDay(1), ym.atEndOfMonth());

        long presentDays = rows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.PRESENT || r.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        long absentDays = rows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ABSENT).count();
        long leaveDays = rows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
        long lateArrivals = rows.stream().filter(r -> r.getLateMinutes() > 0).count();
        long totalWorkMinutes = rows.stream().mapToLong(AttendanceDaily::getTotalWorkMinutes).sum();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("year", ym.getYear());
        summary.put("month", ym.getMonthValue());
        summary.put("presentDays", presentDays);
        summary.put("absentDays", absentDays);
        summary.put("leaveDays", leaveDays);
        summary.put("lateArrivals", lateArrivals);
        summary.put("totalWorkMinutes", totalWorkMinutes);
        summary.put("history", rows);
        return summary;
    }

    private String requireEmployeeId(UserPrincipal principal) {
        if (principal.employeeId() == null || principal.employeeId().isBlank()) {
            throw ApiException.badRequest("No employee profile is linked to this account.");
        }
        return principal.employeeId();
    }
}
