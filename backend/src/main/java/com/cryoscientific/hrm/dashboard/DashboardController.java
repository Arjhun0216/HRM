package com.cryoscientific.hrm.dashboard;

import com.cryoscientific.hrm.audit.AuditLog;
import com.cryoscientific.hrm.audit.AuditLogRepository;
import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.auth.User;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.biometric.DeviceRepository;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final AttendanceService attendanceService;

    @GetMapping("/hr")
    public Map<String, Object> hrDashboard(@RequestParam(required = false) LocalDate date,
                                           @RequestParam(required = false) String departmentId) {
        LocalDate target = date != null ? date : LocalDate.now(attendanceService.getOrgZone());

        List<Employee> allEmployees = employeeRepository.findAll();
        List<Employee> filtered = (departmentId != null && !departmentId.isBlank())
                ? allEmployees.stream().filter(e -> departmentId.equals(e.getDepartmentId())).toList()
                : allEmployees;

        Set<String> filteredIds = filtered.stream().map(Employee::getEmployeeId).collect(Collectors.toSet());
        long totalEmployees = filtered.size();
        long activeEmployees = filtered.stream().filter(e -> e.getEmploymentStatus() == EmploymentStatus.ACTIVE).count();

        List<AttendanceDaily> daily = attendanceDailyRepository.findByDate(target).stream()
                .filter(d -> filteredIds.contains(d.getInternalEmployeeId()))
                .toList();

        long presentToday = daily.stream().filter(d ->
                d.getStatus() == AttendanceDaily.Status.PRESENT || d.getStatus() == AttendanceDaily.Status.HALF_DAY).count();
        long onLeaveToday = daily.stream().filter(d -> d.getStatus() == AttendanceDaily.Status.ON_LEAVE).count();
        long lateToday = daily.stream().filter(d -> d.getLateMinutes() > 0).count();
        long absentToday = Math.max(0, activeEmployees - presentToday - onLeaveToday);
        double attendancePct = activeEmployees > 0 ? Math.round((presentToday * 1000.0) / activeEmployees) / 10.0 : 0.0;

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
            weeklyTrend.add(Map.of("date", d.toString(), "present", p, "absent", a, "leave", l));
        }

        // Department-wise attendance for target date
        Map<String, String> deptNames = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(Department::getId, Department::getName));
        Map<String, String> empDept = allEmployees.stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, e -> e.getDepartmentId() == null ? "" : e.getDepartmentId()));
        Map<String, Long> deptPresent = daily.stream()
                .filter(d -> d.getStatus() == AttendanceDaily.Status.PRESENT || d.getStatus() == AttendanceDaily.Status.HALF_DAY)
                .collect(Collectors.groupingBy(d -> deptNames.getOrDefault(empDept.getOrDefault(d.getInternalEmployeeId(), ""), "Unassigned"), Collectors.counting()));

        List<Map<String, Object>> departmentBreakdown = deptNames.values().stream()
                .map(name -> Map.<String, Object>of("department", name, "present", deptPresent.getOrDefault(name, 0L)))
                .toList();

        // Devices with live online indicator (heartbeat within last 5 minutes)
        Instant onlineThreshold = Instant.now().minus(Duration.ofMinutes(5));
        List<Map<String, Object>> devices = deviceRepository.findAll().stream().map(dev -> {
            boolean online = dev.getLastHeartbeatAt() != null && dev.getLastHeartbeatAt().isAfter(onlineThreshold);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", dev.getId());
            m.put("serialNumber", dev.getSerialNumber());
            m.put("deviceName", dev.getDeviceName());
            m.put("firmwareVersion", dev.getFirmwareVersion());
            m.put("pushProtocolVersion", dev.getPushProtocolVersion());
            m.put("lastHeartbeatAt", dev.getLastHeartbeatAt());
            m.put("online", online);
            m.put("active", dev.isActive());
            return m;
        }).toList();

        List<AuditLog> recentActivities = auditLogRepository.findTop100ByOrderByCreatedAtDesc()
                .stream().limit(20).toList();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("date", target.toString());
        res.put("timezone", attendanceService.getOrgZone().getId());
        res.put("stats", Map.of(
                "totalEmployees", totalEmployees,
                "activeEmployees", activeEmployees,
                "presentToday", presentToday,
                "absentToday", absentToday,
                "onLeaveToday", onLeaveToday,
                "lateArrivals", lateToday,
                "attendancePercentage", attendancePct
        ));
        res.put("weeklyTrend", weeklyTrend);
        res.put("departmentBreakdown", departmentBreakdown);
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
