package com.cryoscientific.hrm.dashboard;

import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.User;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.biometric.DeviceRepository;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentStatus;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.cryoscientific.hrm.leave.LeaveRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DepartmentService departmentService;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final AttendanceService attendanceService;

    @GetMapping("/hr")
    public Map<String, Object> hrDashboard(@RequestParam(required = false) LocalDate date,
                                           @RequestParam(required = false) String departmentId,
                                           @AuthenticationPrincipal UserPrincipal actor) {
        ZoneId zone = attendanceService.getOrgZone();
        LocalDate target = date != null ? date : LocalDate.now(zone);
        boolean isToday = target.equals(LocalDate.now(zone));
        Instant now = Instant.now();

        Optional<Set<String>> scopedDepts = departmentService.resolveScopedDepartmentIds(actor);
        List<Department> allDepartments = departmentRepository.findAll();
        List<Department> visibleDepartments = scopedDepts.isEmpty()
                ? allDepartments
                : allDepartments.stream().filter(d -> scopedDepts.get().contains(d.getId())).toList();

        List<Employee> allEmployees = employeeRepository.findAll();
        List<Employee> scopedEmployees = scopedDepts.isEmpty()
                ? allEmployees
                : allEmployees.stream()
                        .filter(e -> e.getDepartmentId() != null && scopedDepts.get().contains(e.getDepartmentId()))
                        .toList();

        List<Employee> filtered = (departmentId != null && !departmentId.isBlank())
                ? scopedEmployees.stream().filter(e -> departmentId.equals(e.getDepartmentId())).toList()
                : scopedEmployees;

        Set<String> filteredIds = filtered.stream().map(Employee::getEmployeeId).collect(Collectors.toSet());
        long totalEmployees = filtered.size();
        long activeEmployees = filtered.stream().filter(e -> e.getEmploymentStatus() == EmploymentStatus.ACTIVE).count();

        List<AttendanceDaily> daily = attendanceDailyRepository.findByDate(target).stream()
                .filter(d -> filteredIds.contains(d.getInternalEmployeeId()))
                .toList();
        // Auto-repair stale today records created by older punch/break logic (respects manualOverride)
        if (isToday) {
            boolean refreshed = false;
            for (AttendanceDaily rec : daily) {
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
                daily = attendanceDailyRepository.findByDate(target).stream()
                        .filter(d -> filteredIds.contains(d.getInternalEmployeeId()))
                        .toList();
            }
        }
        Map<String, AttendanceDaily> dailyByEmp = daily.stream()
                .collect(Collectors.toMap(AttendanceDaily::getInternalEmployeeId, d -> d, (a, b) -> a));

        // Approved leaves for target date (used as exact absence reason in attendance sheet)
        Map<String, LeaveRequest> approvedLeaveByEmp = leaveRequestRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        LeaveRequest.Status.APPROVED, target, target)
                .stream()
                .collect(Collectors.toMap(LeaveRequest::getInternalEmployeeId, lr -> lr, (a, b) -> a));

        long presentToday = daily.stream().filter(d ->
                d.getStatus() == AttendanceDaily.Status.PRESENT || d.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        long onLeaveToday = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
        long missingPunchToday = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.MISSING_PUNCH).count();
        long lateToday = daily.stream().filter(d -> d.getLateMinutes() > 0).count();
        long absentToday = Math.max(0, activeEmployees - presentToday - onLeaveToday - missingPunchToday);
        double attendancePct = activeEmployees > 0 ? Math.round((presentToday * 1000.0) / activeEmployees) / 10.0 : 0.0;

        long totalBreakMinutes = daily.stream().mapToLong(AttendanceDaily::getTotalBreakMinutes).sum();
        long employeesWithBreaks = daily.stream().filter(d -> d.getTotalBreakMinutes() > 0).count();
        long avgBreakMinutes = employeesWithBreaks > 0 ? Math.round((double) totalBreakMinutes / employeesWithBreaks) : 0;

        // Build per-employee attendance sheet rows
        Map<String, String> deptNameById = allDepartments.stream()
                .collect(Collectors.toMap(Department::getId, Department::getName, (a, b) -> a));
        Map<String, String> namesByEmpId = allEmployees.stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Employee::getFullName, (a, b) -> a));

        List<Map<String, Object>> employeeSheet = new ArrayList<>();
        for (Employee emp : filtered) {
            AttendanceDaily rec = dailyByEmp.get(emp.getEmployeeId());
            LeaveRequest leave = approvedLeaveByEmp.get(emp.getEmployeeId());
            String status = rec != null && rec.getStatus() != null
                    ? rec.getStatus().name()
                    : (leave != null ? "ON_LEAVE" : "ABSENT");

            long activeMinutes = 0;
            if (rec != null) {
                if (rec.getTotalWorkMinutes() > 0) {
                    activeMinutes = rec.getTotalWorkMinutes();
                } else if (isToday && rec.getFirstCheckIn() != null && rec.getLastCheckOut() == null) {
                    activeMinutes = Math.max(0, Duration.between(rec.getFirstCheckIn(), now).toMinutes() - rec.getTotalBreakMinutes());
                }
            }

            String absentReason = null;
            if ("ON_LEAVE".equals(status) && leave != null) {
                absentReason = leave.getLeaveType() + " Leave" + (leave.getReason() != null && !leave.getReason().isBlank() ? ": " + leave.getReason() : "");
            } else if ("WEEK_OFF".equals(status)) {
                absentReason = "Scheduled Week Off";
            } else if ("ABSENT".equals(status)) {
                absentReason = "No punch recorded on " + target;
            } else if ("MISSING_PUNCH".equals(status)) {
                absentReason = "Missing logout punch";
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("employeeId", emp.getEmployeeId());
            row.put("fullName", emp.getFullName());
            row.put("designation", emp.getDesignation() == null ? "Staff" : emp.getDesignation());
            row.put("email", emp.getEmail());
            row.put("departmentId", emp.getDepartmentId());
            row.put("departmentName", emp.getDepartmentId() != null ? deptNameById.getOrDefault(emp.getDepartmentId(), "Unassigned") : "Unassigned");
            row.put("date", target.toString());
            row.put("status", status);
            row.put("firstCheckIn", rec != null ? rec.getFirstCheckIn() : null);
            row.put("lastCheckOut", rec != null ? rec.getLastCheckOut() : null);
            row.put("activeMinutes", activeMinutes);
            row.put("totalBreakMinutes", rec != null ? rec.getTotalBreakMinutes() : 0L);
            row.put("lateMinutes", rec != null ? rec.getLateMinutes() : 0L);
            row.put("absentReason", absentReason);
            employeeSheet.add(row);
        }

        // Pie Chart: Average Working Hours per employee (for Manager: per-dept avg across active employees; for Team Lead: each employee)
        List<Map<String, Object>> workingHoursPie = new ArrayList<>();
        if (actor != null && actor.role() == Role.DEPARTMENT_HEAD) {
            for (Map<String, Object> row : employeeSheet) {
                long mins = ((Number) row.get("activeMinutes")).longValue();
                if (mins > 0) {
                    workingHoursPie.add(Map.of(
                            "name", row.get("fullName"),
                            "value", Math.round((mins / 60.0) * 100.0) / 100.0,
                            "minutes", mins,
                            "label", formatMinutesAsHmm(mins)
                    ));
                }
            }
        } else {
            Map<String, Long> deptMins = new LinkedHashMap<>();
            Map<String, Long> deptEmpCount = new LinkedHashMap<>();
            for (Map<String, Object> row : employeeSheet) {
                String dName = String.valueOf(row.get("departmentName"));
                long mins = ((Number) row.get("activeMinutes")).longValue();
                if (mins > 0) {
                    deptMins.merge(dName, mins, Long::sum);
                    deptEmpCount.merge(dName, 1L, Long::sum);
                }
            }
            for (var e : deptMins.entrySet()) {
                long count = deptEmpCount.getOrDefault(e.getKey(), 1L);
                long avgMins = Math.round((double) e.getValue() / count);
                workingHoursPie.add(Map.of(
                        "name", e.getKey(),
                        "value", Math.round((avgMins / 60.0) * 100.0) / 100.0,
                        "minutes", avgMins,
                        "label", formatMinutesAsHmm(avgMins)
                ));
            }
        }

        // Login / Logout time distribution pie charts
        Map<String, Long> loginBuckets = new LinkedHashMap<>();
        loginBuckets.put("6:00 – 8:00 AM", 0L);
        loginBuckets.put("8:00 – 9:00 AM", 0L);
        loginBuckets.put("9:00 – 10:00 AM", 0L);
        loginBuckets.put("10:00 – 11:00 AM", 0L);
        loginBuckets.put("After 11:00 AM", 0L);

        Map<String, Long> logoutBuckets = new LinkedHashMap<>();
        logoutBuckets.put("Before 5:00 PM", 0L);
        logoutBuckets.put("5:00 – 6:00 PM", 0L);
        logoutBuckets.put("6:00 – 7:00 PM", 0L);
        logoutBuckets.put("7:00 – 8:00 PM", 0L);
        logoutBuckets.put("After 8:00 PM", 0L);
        logoutBuckets.put("Still Logged In", 0L);

        for (AttendanceDaily rec : daily) {
            if (rec.getFirstCheckIn() != null) {
                int hour = rec.getFirstCheckIn().atZone(zone).getHour();
                if (hour >= 6 && hour < 8) loginBuckets.merge("6:00 – 8:00 AM", 1L, Long::sum);
                else if (hour == 8) loginBuckets.merge("8:00 – 9:00 AM", 1L, Long::sum);
                else if (hour == 9) loginBuckets.merge("9:00 – 10:00 AM", 1L, Long::sum);
                else if (hour == 10) loginBuckets.merge("10:00 – 11:00 AM", 1L, Long::sum);
                else if (hour >= 11) loginBuckets.merge("After 11:00 AM", 1L, Long::sum);

                if (rec.getLastCheckOut() == null) {
                    logoutBuckets.merge("Still Logged In", 1L, Long::sum);
                } else {
                    int outHour = rec.getLastCheckOut().atZone(zone).getHour();
                    if (outHour < 17) logoutBuckets.merge("Before 5:00 PM", 1L, Long::sum);
                    else if (outHour == 17) logoutBuckets.merge("5:00 – 6:00 PM", 1L, Long::sum);
                    else if (outHour == 18) logoutBuckets.merge("6:00 – 7:00 PM", 1L, Long::sum);
                    else if (outHour == 19) logoutBuckets.merge("7:00 – 8:00 PM", 1L, Long::sum);
                    else logoutBuckets.merge("After 8:00 PM", 1L, Long::sum);
                }
            }
        }

        List<Map<String, Object>> loginTimeDistribution = loginBuckets.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .map(e -> Map.<String, Object>of("name", e.getKey(), "value", e.getValue()))
                .toList();

        List<Map<String, Object>> logoutTimeDistribution = logoutBuckets.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .map(e -> Map.<String, Object>of("name", e.getKey(), "value", e.getValue()))
                .toList();

        // Attendance Status Distribution
        long fullPresent = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.PRESENT).count();
        long halfDay = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        List<Map<String, Object>> statusDistribution = new ArrayList<>();
        if (fullPresent > 0) statusDistribution.add(Map.of("name", "Present", "value", fullPresent, "color", "#0ea5e9"));
        if (halfDay > 0) statusDistribution.add(Map.of("name", "Half Day", "value", halfDay, "color", "#38bdf8"));
        if (missingPunchToday > 0) statusDistribution.add(Map.of("name", "Missing Out Punch", "value", missingPunchToday, "color", "#f59e0b"));
        if (onLeaveToday > 0) statusDistribution.add(Map.of("name", "On Leave", "value", onLeaveToday, "color", "#6366f1"));
        if (absentToday > 0) statusDistribution.add(Map.of("name", "Absent", "value", absentToday, "color", "#f43f5e"));

        // 7-day trend
        LocalDate weekStart = target.minusDays(6);
        List<AttendanceDaily> weekRows = attendanceDailyRepository.findByDateBetween(weekStart, target).stream()
                .filter(d -> filteredIds.contains(d.getInternalEmployeeId()))
                .toList();
        Map<LocalDate, List<AttendanceDaily>> byDate = weekRows.stream()
                .collect(Collectors.groupingBy(AttendanceDaily::getDate));
        List<Map<String, Object>> weeklyTrend = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate d = weekStart.plusDays(i);
            List<AttendanceDaily> dayRows = byDate.getOrDefault(d, List.of());
            long p = dayRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.PRESENT || r.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
            long a = dayRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ABSENT).count();
            long l = dayRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
            weeklyTrend.add(Map.of("date", d.toString().substring(5), "present", p, "absent", a, "leave", l));
        }

        // Department boxes + Attendance % pie chart + full department sheets
        List<Map<String, Object>> departmentBreakdown = new ArrayList<>();
        List<Map<String, Object>> departmentAttendancePctPie = new ArrayList<>();
        for (Department dept : visibleDepartments) {
            List<Map<String, Object>> deptSheet = employeeSheet.stream()
                    .filter(r -> dept.getId().equals(r.get("departmentId")))
                    .toList();
            long dTotal = deptSheet.size();
            long dPresent = deptSheet.stream().filter(r -> "PRESENT".equals(r.get("status")) || "HALF_DAY".equals(r.get("status"))).count();
            long dLeave = deptSheet.stream().filter(r -> "ON_LEAVE".equals(r.get("status"))).count();
            long dAbsent = Math.max(0, dTotal - dPresent - dLeave);
            double dPct = dTotal > 0 ? Math.round((dPresent * 1000.0) / dTotal) / 10.0 : 0.0;
            String headName = dept.getHeadEmployeeId() != null ? namesByEmpId.getOrDefault(dept.getHeadEmployeeId(), dept.getHeadEmployeeId()) : "Unassigned";

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", dept.getId());
            row.put("department", dept.getName());
            row.put("headEmployeeId", dept.getHeadEmployeeId());
            row.put("headName", headName);
            row.put("total", dTotal);
            row.put("present", dPresent);
            row.put("absent", dAbsent);
            row.put("onLeave", dLeave);
            row.put("attendancePct", dPct);
            row.put("sheet", deptSheet);
            departmentBreakdown.add(row);

            if (dPct > 0 || dTotal > 0) {
                departmentAttendancePctPie.add(Map.of("name", dept.getName(), "value", dPct));
            }
        }

        // Devices (HR_ADMIN only — hidden from MANAGER and Team Leaders)
        List<Map<String, Object>> devices = List.of();
        if (actor == null || actor.role() == Role.HR_ADMIN) {
            Instant onlineThreshold = Instant.now().minus(Duration.ofMinutes(5));
            devices = deviceRepository.findAll().stream().map(dev -> {
                boolean online = dev.getLastHeartbeatAt() != null && dev.getLastHeartbeatAt().isAfter(onlineThreshold);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", dev.getId());
                m.put("serialNumber", dev.getSerialNumber());
                m.put("deviceName", dev.getDeviceName());
                m.put("reportedUserCount", dev.getReportedUserCount());
                m.put("reportedTransactionCount", dev.getReportedTransactionCount());
                m.put("lastHeartbeatAt", dev.getLastHeartbeatAt());
                m.put("online", online);
                m.put("active", dev.isActive());
                return m;
            }).toList();
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalEmployees", totalEmployees);
        stats.put("activeEmployees", activeEmployees);
        stats.put("totalDepartments", visibleDepartments.size());
        stats.put("presentToday", presentToday);
        stats.put("absentToday", absentToday);
        stats.put("onLeaveToday", onLeaveToday);
        stats.put("missingPunchToday", missingPunchToday);
        stats.put("lateArrivals", lateToday);
        stats.put("attendancePercentage", attendancePct);
        stats.put("totalBreakMinutes", totalBreakMinutes);
        stats.put("avgBreakMinutes", avgBreakMinutes);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("date", target.toString());
        res.put("timezone", zone.getId());
        res.put("scope", (actor != null && actor.role() == Role.DEPARTMENT_HEAD) ? "DEPARTMENT" : "ALL");
        res.put("stats", stats);
        res.put("departmentBreakdown", departmentBreakdown);
        res.put("employeeSheet", employeeSheet);
        res.put("departmentAttendancePctPie", departmentAttendancePctPie);
        res.put("workingHoursPie", workingHoursPie);
        res.put("loginTimeDistribution", loginTimeDistribution);
        res.put("logoutTimeDistribution", logoutTimeDistribution);
        res.put("statusDistribution", statusDistribution);
        res.put("weeklyTrend", weeklyTrend);
        res.put("devices", devices);
        return res;
    }

    @GetMapping("/me")
    public Map<String, Object> employeeDashboard(@AuthenticationPrincipal UserPrincipal principal) {
        String empId = principal.employeeId();
        ZoneId zone = attendanceService.getOrgZone();
        LocalDate today = LocalDate.now(zone);
        YearMonth ym = YearMonth.from(today);
        boolean mustChangePassword = userRepository.findById(principal.id())
                .map(User::isMustChangePassword)
                .orElse(false);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("username", principal.username());
        res.put("email", principal.email());
        res.put("role", principal.role());
        res.put("employeeId", empId);
        res.put("today", today.toString());
        res.put("mustChangePassword", mustChangePassword);

        if (empId == null || empId.isBlank()) {
            res.put("profile", null);
            res.put("todayAttendance", null);
            res.put("activeDurationMinutes", 0L);
            res.put("monthlySummary", Map.of("presentDays", 0, "absentDays", 0, "leaveDays", 0, "lateArrivals", 0));
            res.put("recentHistory", List.of());
            return res;
        }

        Employee profile = employeeRepository.findByEmployeeId(empId).orElse(null);
        AttendanceDaily todayRec = attendanceDailyRepository.findByInternalEmployeeIdAndDate(empId, today).orElse(null);
        long activeDurationMinutes = 0;
        if (todayRec != null) {
            if (todayRec.getTotalWorkMinutes() > 0) {
                activeDurationMinutes = todayRec.getTotalWorkMinutes();
            } else if (todayRec.getFirstCheckIn() != null && todayRec.getLastCheckOut() == null) {
                activeDurationMinutes = Math.max(0, Duration.between(todayRec.getFirstCheckIn(), Instant.now()).toMinutes() - todayRec.getTotalBreakMinutes());
            }
        }

        List<AttendanceDaily> monthRows = attendanceDailyRepository
                .findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(empId, ym.atDay(1), ym.atEndOfMonth());

        long presentDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.PRESENT || r.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        long absentDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ABSENT).count();
        long leaveDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
        long lateArrivals = monthRows.stream().filter(r -> r.getLateMinutes() > 0).count();

        res.put("profile", profile);
        res.put("todayAttendance", todayRec);
        res.put("activeDurationMinutes", activeDurationMinutes);
        res.put("monthlySummary", Map.of(
                "presentDays", presentDays,
                "absentDays", absentDays,
                "leaveDays", leaveDays,
                "lateArrivals", lateArrivals
        ));
        res.put("recentHistory", monthRows.stream().limit(10).toList());
        return res;
    }

    private String formatMinutesAsHmm(long totalMinutes) {
        long safe = Math.max(0, totalMinutes);
        return (safe / 60) + "." + String.format("%02d", safe % 60);
    }
}
