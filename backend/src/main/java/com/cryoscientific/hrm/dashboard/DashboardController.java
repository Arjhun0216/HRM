package com.cryoscientific.hrm.dashboard;

import com.cryoscientific.hrm.audit.AuditLog;
import com.cryoscientific.hrm.audit.AuditLogRepository;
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
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final AttendanceService attendanceService;

    @GetMapping("/hr")
    public Map<String, Object> hrDashboard(@RequestParam(required = false) LocalDate date,
                                           @RequestParam(required = false) String departmentId,
                                           @AuthenticationPrincipal UserPrincipal actor) {
        ZoneId zone = attendanceService.getOrgZone();
        LocalDate target = date != null ? date : LocalDate.now(zone);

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

        // Pie Chart 1: Login time buckets (after 6:00 AM)
        Map<String, Long> loginBuckets = new LinkedHashMap<>();
        loginBuckets.put("6:00 – 8:00 AM", 0L);
        loginBuckets.put("8:00 – 9:00 AM", 0L);
        loginBuckets.put("9:00 – 10:00 AM", 0L);
        loginBuckets.put("10:00 – 11:00 AM", 0L);
        loginBuckets.put("After 11:00 AM", 0L);

        // Pie Chart 2: Logout time buckets (before 11:59 PM)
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

        // Pie Chart 3: Attendance Status Distribution
        long fullPresent = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.PRESENT).count();
        long halfDay = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        List<Map<String, Object>> statusDistribution = new ArrayList<>();
        if (fullPresent > 0) statusDistribution.add(Map.of("name", "Present", "value", fullPresent, "color", "#0ea5e9"));
        if (halfDay > 0) statusDistribution.add(Map.of("name", "Half Day", "value", halfDay, "color", "#38bdf8"));
        if (missingPunchToday > 0) statusDistribution.add(Map.of("name", "Logged In / Pending Out", "value", missingPunchToday, "color", "#f59e0b"));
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

        // Department-wise breakdown & hierarchy tree
        Map<String, String> namesByEmpId = allEmployees.stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Employee::getFullName, (a, b) -> a));
        Map<String, AttendanceDaily> dailyByEmp = daily.stream()
                .collect(Collectors.toMap(AttendanceDaily::getInternalEmployeeId, d -> d, (a, b) -> a));

        List<Map<String, Object>> departmentBreakdown = new ArrayList<>();
        List<Map<String, Object>> hierarchy = new ArrayList<>();
        for (Department dept : visibleDepartments) {
            List<Employee> deptEmps = scopedEmployees.stream()
                    .filter(e -> dept.getId().equals(e.getDepartmentId()))
                    .toList();
            long dPresent = deptEmps.stream()
                    .map(e -> dailyByEmp.get(e.getEmployeeId()))
                    .filter(r -> r != null && (r.getStatus() == AttendanceDaily.Status.PRESENT || r.getStatus() == AttendanceDaily.Status.HALF_DAY))
                    .count();
            long dLeave = deptEmps.stream()
                    .map(e -> dailyByEmp.get(e.getEmployeeId()))
                    .filter(r -> r != null && r.getStatus() == AttendanceDaily.Status.ON_LEAVE)
                    .count();
            long dTotal = deptEmps.size();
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
            departmentBreakdown.add(row);

            Map<String, Object> node = new LinkedHashMap<>();
            node.put("departmentId", dept.getId());
            node.put("departmentName", dept.getName());
            node.put("headEmployeeId", dept.getHeadEmployeeId());
            node.put("headName", headName);
            node.put("memberCount", dTotal);
            node.put("members", deptEmps.stream()
                    .map(e -> Map.of(
                            "employeeId", e.getEmployeeId(),
                            "fullName", e.getFullName(),
                            "designation", e.getDesignation() == null ? "Staff" : e.getDesignation(),
                            "isHead", e.getEmployeeId().equals(dept.getHeadEmployeeId())
                    ))
                    .toList());
            hierarchy.add(node);
        }

        // Devices (shown only to Manager / HR_ADMIN)
        List<Map<String, Object>> devices = List.of();
        List<AuditLog> recentActivities = List.of();
        if (actor == null || actor.role() == Role.HR_ADMIN) {
            Instant onlineThreshold = Instant.now().minus(Duration.ofMinutes(5));
            devices = deviceRepository.findAll().stream().map(dev -> {
                boolean online = dev.getLastHeartbeatAt() != null && dev.getLastHeartbeatAt().isAfter(onlineThreshold);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", dev.getId());
                m.put("serialNumber", dev.getSerialNumber());
                m.put("deviceName", dev.getDeviceName());
                m.put("firmwareVersion", dev.getFirmwareVersion());
                m.put("pushProtocolVersion", dev.getPushProtocolVersion());
                m.put("reportedUserCount", dev.getReportedUserCount());
                m.put("reportedTransactionCount", dev.getReportedTransactionCount());
                m.put("lastHeartbeatAt", dev.getLastHeartbeatAt());
                m.put("online", online);
                m.put("active", dev.isActive());
                return m;
            }).toList();

            recentActivities = auditLogRepository.findTop100ByOrderByCreatedAtDesc()
                    .stream().limit(20).toList();
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("date", target.toString());
        res.put("timezone", zone.getId());
        res.put("scope", (actor != null && actor.role() == Role.DEPARTMENT_HEAD) ? "DEPARTMENT" : "ALL");
        res.put("stats", Map.of(
                "totalEmployees", totalEmployees,
                "activeEmployees", activeEmployees,
                "presentToday", presentToday,
                "absentToday", absentToday,
                "onLeaveToday", onLeaveToday,
                "missingPunchToday", missingPunchToday,
                "lateArrivals", lateToday,
                "attendancePercentage", attendancePct,
                "totalBreakMinutes", totalBreakMinutes,
                "avgBreakMinutes", avgBreakMinutes
        ));
        res.put("loginTimeDistribution", loginTimeDistribution);
        res.put("logoutTimeDistribution", logoutTimeDistribution);
        res.put("statusDistribution", statusDistribution);
        res.put("weeklyTrend", weeklyTrend);
        res.put("departmentBreakdown", departmentBreakdown);
        res.put("hierarchy", hierarchy);
        res.put("devices", devices);
        res.put("recentActivities", recentActivities);
        return res;
    }

    @GetMapping("/me")
    public Map<String, Object> employeeDashboard(@AuthenticationPrincipal UserPrincipal principal) {
        String empId = principal.employeeId();
        LocalDate today = LocalDate.now(attendanceService.getOrgZone());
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
            res.put("monthlySummary", Map.of("presentDays", 0, "absentDays", 0, "leaveDays", 0, "lateArrivals", 0));
            res.put("recentHistory", List.of());
            return res;
        }

        Employee profile = employeeRepository.findByEmployeeId(empId).orElse(null);
        AttendanceDaily todayRec = attendanceDailyRepository.findByInternalEmployeeIdAndDate(empId, today).orElse(null);
        List<AttendanceDaily> monthRows = attendanceDailyRepository
                .findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(empId, ym.atDay(1), ym.atEndOfMonth());

        long presentDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.PRESENT || r.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        long absentDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ABSENT).count();
        long leaveDays = monthRows.stream().filter(r -> r.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
        long lateArrivals = monthRows.stream().filter(r -> r.getLateMinutes() > 0).count();

        res.put("profile", profile);
        res.put("todayAttendance", todayRec);
        res.put("monthlySummary", Map.of(
                "presentDays", presentDays,
                "absentDays", absentDays,
                "leaveDays", leaveDays,
                "lateArrivals", lateArrivals
        ));
        res.put("recentHistory", monthRows.stream().limit(10).toList());
        return res;
    }
}
