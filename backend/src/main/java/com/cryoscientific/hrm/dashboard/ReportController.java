package com.cryoscientific.hrm.dashboard;

import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.biometric.DeviceUser;
import com.cryoscientific.hrm.biometric.DeviceUserRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.cryoscientific.hrm.leave.LeaveRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates formal Department and Employee Attendance Reports (excluding Sundays)
 * with Team Leader sorted first, remaining staff sorted alphabetically,
 * and analytics for attendance %, average login time, and average break duration.
 */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME_12H = DateTimeFormatter.ofPattern("hh:mm a");

    private final DepartmentService departmentService;
    private final EmployeeRepository employeeRepository;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final DeviceUserRepository deviceUserRepository;
    private final AttendanceService attendanceService;

    @GetMapping("/department/{departmentId}")
    public Map<String, Object> departmentReport(
            @PathVariable String departmentId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal UserPrincipal actor
    ) {
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isPresent() && !scoped.get().contains(departmentId)) {
            throw ApiException.forbidden("You can only view reports for your own department.");
        }

        ZoneId zone = attendanceService.getOrgZone();
        LocalDate today = LocalDate.now(zone);
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        if (end.isBefore(start)) {
            throw ApiException.badRequest("End date cannot be before start date.");
        }

        Department dept = departmentService.getOrThrow(departmentId);
        List<LocalDate> workingDates = allDatesInRange(start, end);
        int totalWorkingDays = workingDates.size();
        String headId = dept.getHeadEmployeeId();

        // Sort: Team Leader first, then ascending alphabetical by fullName
        List<Employee> members = new ArrayList<>(employeeRepository.findByDepartmentId(dept.getId()));
        members.sort((a, b) -> {
            boolean aHead = headId != null && headId.equals(a.getEmployeeId());
            boolean bHead = headId != null && headId.equals(b.getEmployeeId());
            if (aHead != bHead) return aHead ? -1 : 1;
            String an = a.getFullName() == null ? "" : a.getFullName();
            String bn = b.getFullName() == null ? "" : b.getFullName();
            return an.compareToIgnoreCase(bn);
        });

        List<AttendanceDaily> rangeLogs = attendanceDailyRepository.findByDateBetween(start, end);
        Map<String, List<AttendanceDaily>> byEmp = rangeLogs.stream()
                .collect(Collectors.groupingBy(AttendanceDaily::getInternalEmployeeId));

        Map<String, String> machineIdByEmp = deviceUserRepository.findAll().stream()
                .filter(du -> du.getInternalEmployeeId() != null && !du.getInternalEmployeeId().isBlank())
                .collect(Collectors.toMap(DeviceUser::getInternalEmployeeId, DeviceUser::getDeviceUserId, (a, b) -> a));

        List<Map<String, Object>> employeeRows = new ArrayList<>();
        List<Map<String, Object>> memberChartData = new ArrayList<>();
        long deptTotalPresent = 0;
        long deptTotalAbsent = 0;
        long deptTotalLoginMins = 0;
        long deptLoginSamples = 0;
        long deptTotalBreakMins = 0;
        long deptBreakSamples = 0;
        long deptTotalWorkMins = 0;
        long deptWorkSamples = 0;
        Instant now = Instant.now();

        int sNo = 1;
        for (Employee emp : members) {
            boolean isHead = headId != null && headId.equals(emp.getEmployeeId());
            LocalDate empStart = (emp.getJoiningDate() != null && emp.getJoiningDate().isAfter(start))
                    ? emp.getJoiningDate()
                    : start;
            List<LocalDate> empWorkingDates = empStart.isAfter(end) ? List.of() : allDatesInRange(empStart, end);
            int empTotalWorkingDays = empWorkingDates.size();

            Map<LocalDate, AttendanceDaily> dailyByDate = byEmp.getOrDefault(emp.getEmployeeId(), List.of()).stream()
                    .collect(Collectors.toMap(AttendanceDaily::getDate, d -> d, (a, b) -> a));
            if (!empStart.isAfter(today) && !end.isBefore(today)) {
                AttendanceDaily todayRec = dailyByDate.get(today);
                if (todayRec == null || todayRec.getFirstCheckIn() == null) {
                    attendanceService.processDateForEmployee(emp.getEmployeeId(), today);
                    attendanceDailyRepository.findByInternalEmployeeIdAndDate(emp.getEmployeeId(), today)
                            .ifPresent(d -> dailyByDate.put(today, d));
                }
            }

            int presentDays = 0;
            int absentDays = 0;
            long loginMinsSum = 0;
            int loginCount = 0;
            long breakMinsSum = 0;
            int breakCount = 0;
            long workMinsSum = 0;
            int workCount = 0;

            for (LocalDate d : empWorkingDates) {
                AttendanceDaily rec = dailyByDate.get(d);
                boolean loggedIn = rec != null && (rec.getStatus() == AttendanceDaily.Status.PRESENT
                        || rec.getStatus() == AttendanceDaily.Status.HALF_DAY
                        || rec.getFirstCheckIn() != null);
                if (loggedIn) {
                    presentDays++;
                    if (rec.getFirstCheckIn() != null) {
                        ZonedDateTime zdt = rec.getFirstCheckIn().atZone(zone);
                        int minsFromMidnight = zdt.getHour() * 60 + zdt.getMinute();
                        loginMinsSum += minsFromMidnight;
                        loginCount++;
                    }
                    long dayWork = rec.getTotalWorkMinutes();
                    if (dayWork <= 0 && d.equals(today) && rec.getFirstCheckIn() != null && rec.getLastCheckOut() == null) {
                        dayWork = Math.max(0, Duration.between(rec.getFirstCheckIn(), now).toMinutes() - rec.getTotalBreakMinutes());
                    }
                    if (dayWork > 0) {
                        workMinsSum += dayWork;
                        workCount++;
                    }
                    if (rec.getTotalBreakMinutes() > 0) {
                        breakMinsSum += rec.getTotalBreakMinutes();
                        breakCount++;
                    }
                } else {
                    absentDays++;
                }
            }

            deptTotalPresent += presentDays;
            deptTotalAbsent += absentDays;
            deptTotalLoginMins += loginMinsSum;
            deptLoginSamples += loginCount;
            deptTotalBreakMins += breakMinsSum;
            deptBreakSamples += breakCount;
            deptTotalWorkMins += workMinsSum;
            deptWorkSamples += workCount;

            long avgLoginMins = loginCount > 0 ? Math.round((double) loginMinsSum / loginCount) : -1;
            long avgBreakMins = breakCount > 0 ? Math.round((double) breakMinsSum / breakCount) : 0;
            long avgWorkMins = workCount > 0 ? Math.round((double) workMinsSum / workCount) : 0;
            double empPct = empTotalWorkingDays > 0 ? Math.round((presentDays * 1000.0) / empTotalWorkingDays) / 10.0 : 0.0;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sNo", sNo++);
            row.put("id", emp.getId());
            row.put("employeeId", emp.getEmployeeId());
            row.put("fullName", emp.getFullName());
            row.put("designation", emp.getDesignation() == null ? "Staff" : emp.getDesignation());
            row.put("joiningDate", emp.getJoiningDate() != null ? emp.getJoiningDate().toString() : null);
            row.put("email", emp.getEmail());
            row.put("phone", emp.getPhone());
            row.put("machineUserId", machineIdByEmp.get(emp.getEmployeeId()));
            row.put("isTeamLeader", isHead);
            row.put("totalDays", empTotalWorkingDays);
            row.put("presentDays", presentDays);
            row.put("absentDays", absentDays);
            row.put("attendancePct", empPct);
            row.put("avgLoginTime", formatMinutesAsTime(avgLoginMins));
            row.put("avgLoginHourDecimal", avgLoginMins >= 0 ? Math.round((avgLoginMins / 60.0) * 100.0) / 100.0 : 0);
            row.put("avgBreakMinutes", avgBreakMins);
            row.put("avgWorkMinutes", avgWorkMins);
            row.put("avgWorkHrsLabel", formatMinutesAsHmm(avgWorkMins));
            employeeRows.add(row);

            Map<String, Object> chartPoint = new LinkedHashMap<>();
            chartPoint.put("name", emp.getFullName());
            chartPoint.put("avgLoginHour", avgLoginMins >= 0 ? Math.round((avgLoginMins / 60.0) * 100.0) / 100.0 : 0);
            chartPoint.put("avgLoginLabel", avgLoginMins >= 0 ? formatMinutesAsHmm(avgLoginMins) : "0.00");
            chartPoint.put("avgBreakHour", Math.round((avgBreakMins / 60.0) * 100.0) / 100.0);
            chartPoint.put("avgBreakLabel", formatMinutesAsHmm(avgBreakMins));
            chartPoint.put("avgBreakMinutes", avgBreakMins);
            chartPoint.put("attendancePct", empPct);
            memberChartData.add(chartPoint);
        }

        long overallDays = deptTotalPresent + deptTotalAbsent;
        double overallPct = overallDays > 0 ? Math.round((deptTotalPresent * 1000.0) / overallDays) / 10.0 : 0.0;
        long deptAvgLoginMins = deptLoginSamples > 0 ? Math.round((double) deptTotalLoginMins / deptLoginSamples) : -1;
        long deptAvgBreakMins = deptBreakSamples > 0 ? Math.round((double) deptTotalBreakMins / deptBreakSamples) : 0;
        long deptAvgWorkMins = deptWorkSamples > 0 ? Math.round((double) deptTotalWorkMins / deptWorkSamples) : 0;

        String headName = headId != null
                ? members.stream().filter(m -> headId.equals(m.getEmployeeId())).map(Employee::getFullName).findFirst().orElse(headId)
                : "Unassigned";

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalEmployees", members.size());
        summary.put("totalPresentDays", deptTotalPresent);
        summary.put("totalAbsentDays", deptTotalAbsent);
        summary.put("attendancePct", overallPct);
        summary.put("avgLoginTime", formatMinutesAsTime(deptAvgLoginMins));
        summary.put("avgLoginHrsLabel", deptAvgLoginMins >= 0 ? formatMinutesAsHmm(deptAvgLoginMins) : "—");
        summary.put("avgBreakMinutes", deptAvgBreakMins);
        summary.put("avgBreakHrsLabel", formatMinutesAsHmm(deptAvgBreakMins));
        summary.put("avgWorkingMinutes", deptAvgWorkMins);
        summary.put("avgWorkingHrsLabel", formatMinutesAsHmm(deptAvgWorkMins) + " hrs");

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("departmentId", dept.getId());
        res.put("departmentName", dept.getName());
        res.put("departmentCode", dept.getCode());
        res.put("headEmployeeId", headId);
        res.put("headName", headName);
        res.put("from", start.toString());
        res.put("to", end.toString());
        res.put("periodLabel", start.format(PERIOD_FMT) + " - " + end.format(PERIOD_FMT));
        res.put("totalWorkingDays", totalWorkingDays);
        res.put("summary", summary);
        res.put("attendancePie", List.of(
                Map.of("name", "Present", "value", deptTotalPresent, "color", "#0ea5e9"),
                Map.of("name", "Absent", "value", deptTotalAbsent, "color", "#f43f5e")
        ));
        res.put("memberChartData", memberChartData);
        res.put("employees", employeeRows);
        return res;
    }

    @GetMapping("/employee/{employeeId}")
    public Map<String, Object> employeeReport(
            @PathVariable String employeeId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal UserPrincipal actor
    ) {
        Employee emp = employeeRepository.findByEmployeeId(employeeId.trim().toUpperCase(Locale.ROOT))
                .or(() -> employeeRepository.findById(employeeId.trim()))
                .orElseThrow(() -> ApiException.notFound("Employee not found: " + employeeId));

        if (actor != null && actor.role() == Role.EMPLOYEE) {
            if (!emp.getEmployeeId().equals(actor.employeeId())) {
                throw ApiException.forbidden("You can only view your own attendance report.");
            }
        } else if (actor != null && actor.role() == Role.DEPARTMENT_HEAD) {
            Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
            if (scoped.isPresent() && (emp.getDepartmentId() == null || !scoped.get().contains(emp.getDepartmentId()))) {
                throw ApiException.forbidden("You can only view employees in your department.");
            }
        }

        ZoneId zone = attendanceService.getOrgZone();
        LocalDate today = LocalDate.now(zone);
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        if (end.isBefore(start)) {
            throw ApiException.badRequest("End date cannot be before start date.");
        }

        String deptName = emp.getDepartmentId() != null
                ? departmentService.findById(emp.getDepartmentId()).name()
                : "Unassigned";

        String machineUserId = deviceUserRepository.findByInternalEmployeeId(emp.getEmployeeId()).stream()
                .map(DeviceUser::getDeviceUserId)
                .findFirst()
                .orElse(null);

        // Ensure any logged-in raw punch in this range is processed into attendance_daily before building the sheet
        LocalDate effectiveStart = (emp.getJoiningDate() != null && emp.getJoiningDate().isAfter(start))
                ? emp.getJoiningDate()
                : start;
        List<LocalDate> workingDates = effectiveStart.isAfter(end) ? List.of() : allDatesInRange(effectiveStart, end);
        List<AttendanceDaily> empRange = attendanceDailyRepository
                .findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(emp.getEmployeeId(), effectiveStart, end);
        Map<LocalDate, AttendanceDaily> dailyByDate = empRange.stream()
                .collect(Collectors.toMap(AttendanceDaily::getDate, d -> d, (a, b) -> a));
        // If today has no attendance_daily yet (or no firstCheckIn), recalculate once from raw logs
        if (!effectiveStart.isAfter(today) && !end.isBefore(today)) {
            AttendanceDaily todayRec = dailyByDate.get(today);
            if (todayRec == null || todayRec.getFirstCheckIn() == null) {
                attendanceService.processDateForEmployee(emp.getEmployeeId(), today);
                attendanceDailyRepository.findByInternalEmployeeIdAndDate(emp.getEmployeeId(), today)
                        .ifPresent(d -> dailyByDate.put(today, d));
            }
        }

        List<LeaveRequest> empLeaves = leaveRequestRepository
                .findByInternalEmployeeIdOrderByCreatedAtDesc(emp.getEmployeeId()).stream()
                .filter(lr -> lr.getStatus() == LeaveRequest.Status.APPROVED)
                .toList();

        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> dailyChartData = new ArrayList<>();
        int presentDays = 0;
        int absentDays = 0;
        int leaveDays = 0;
        long totalWorkMins = 0;
        long totalBreakMins = 0;
        int breakDays = 0;
        long loginMinsSum = 0;
        int loginDays = 0;
        Instant now = Instant.now();

        int sNo = 1;
        for (LocalDate d : workingDates) {
            AttendanceDaily rec = dailyByDate.get(d);
            LeaveRequest matchingLeave = empLeaves.stream()
                    .filter(lr -> !d.isBefore(lr.getStartDate()) && !d.isAfter(lr.getEndDate()))
                    .findFirst().orElse(null);

            String status;
            if (rec != null && rec.getFirstCheckIn() != null) {
                status = (rec.getStatus() == AttendanceDaily.Status.HALF_DAY) ? "HALF_DAY" : "PRESENT";
            } else if (rec != null && rec.getStatus() != null) {
                status = rec.getStatus().name();
            } else if (matchingLeave != null) {
                status = "ON_LEAVE";
            } else {
                status = "ABSENT";
            }

            long workMins = 0;
            long breakMins = rec != null ? rec.getTotalBreakMinutes() : 0;
            String loginStr = "—";
            String logoutStr = "—";
            double loginHourDec = 0;

            if (rec != null && rec.getFirstCheckIn() != null) {
                ZonedDateTime inZdt = rec.getFirstCheckIn().atZone(zone);
                loginStr = inZdt.format(TIME_12H);
                int minsFromMidnight = inZdt.getHour() * 60 + inZdt.getMinute();
                loginMinsSum += minsFromMidnight;
                loginDays++;
                loginHourDec = Math.round((minsFromMidnight / 60.0) * 100.0) / 100.0;

                if (rec.getLastCheckOut() != null) {
                    logoutStr = rec.getLastCheckOut().atZone(zone).format(TIME_12H);
                    workMins = rec.getTotalWorkMinutes();
                } else if (d.equals(today)) {
                    logoutStr = "Active";
                    workMins = Math.max(0, Duration.between(rec.getFirstCheckIn(), now).toMinutes() - breakMins);
                }
            }

            if ("PRESENT".equals(status) || "HALF_DAY".equals(status)) {
                presentDays++;
            } else if ("ON_LEAVE".equals(status)) {
                leaveDays++;
            } else {
                absentDays++;
            }

            totalWorkMins += workMins;
            if (breakMins > 0) {
                totalBreakMins += breakMins;
                breakDays++;
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sNo", sNo++);
            row.put("date", d.format(PERIOD_FMT));
            row.put("isoDate", d.toString());
            row.put("status", status);
            row.put("statusLabel", "PRESENT".equals(status) ? "Present"
                    : "HALF_DAY".equals(status) ? "Half Day"
                    : "ON_LEAVE".equals(status) ? "Leave"
                    : "Absent");
            row.put("loginTime", loginStr);
            row.put("logoutTime", logoutStr);
            row.put("workMinutes", workMins);
            row.put("breakMinutes", breakMins);
            rows.add(row);

            dailyChartData.add(Map.of(
                    "date", d.format(DateTimeFormatter.ofPattern("dd MMM")),
                    "loginHour", loginHourDec,
                    "breakMinutes", breakMins,
                    "workHours", Math.round((workMins / 60.0) * 100.0) / 100.0
            ));
        }

        int totalDays = workingDates.size();
        double attendancePct = totalDays > 0 ? Math.round((presentDays * 1000.0) / totalDays) / 10.0 : 0.0;
        long avgLoginMins = loginDays > 0 ? Math.round((double) loginMinsSum / loginDays) : -1;
        long avgBreakMins = breakDays > 0 ? Math.round((double) totalBreakMins / breakDays) : 0;

        Map<String, Object> empMap = new LinkedHashMap<>();
        empMap.put("id", emp.getId());
        empMap.put("employeeId", emp.getEmployeeId());
        empMap.put("fullName", emp.getFullName());
        empMap.put("email", emp.getEmail());
        empMap.put("phone", emp.getPhone());
        empMap.put("designation", emp.getDesignation() == null ? "Staff" : emp.getDesignation());
        empMap.put("employmentType", emp.getEmploymentType() != null ? emp.getEmploymentType().name() : "FULL_TIME");
        empMap.put("joiningDate", emp.getJoiningDate() != null ? emp.getJoiningDate().toString() : null);
        empMap.put("departmentId", emp.getDepartmentId());
        empMap.put("departmentName", deptName);
        empMap.put("machineUserId", machineUserId);
        empMap.put("address", emp.getAddress());
        empMap.put("bankDetails", emp.getBankDetails());

        List<Map<String, Object>> pie = new ArrayList<>();
        if (presentDays > 0) pie.add(Map.of("name", "Present", "value", presentDays, "color", "#0ea5e9"));
        if (absentDays > 0) pie.add(Map.of("name", "Absent", "value", absentDays, "color", "#f43f5e"));
        if (leaveDays > 0) pie.add(Map.of("name", "Leave", "value", leaveDays, "color", "#6366f1"));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("employee", empMap);
        res.put("from", start.toString());
        res.put("to", end.toString());
        res.put("effectiveFrom", effectiveStart.toString());
        res.put("periodLabel", effectiveStart.format(PERIOD_FMT) + " - " + end.format(PERIOD_FMT));
        res.put("totalWorkingDays", totalDays);
        res.put("summary", Map.of(
                "totalDays", totalDays,
                "presentDays", presentDays,
                "absentDays", absentDays,
                "leaveDays", leaveDays,
                "attendancePct", attendancePct,
                "avgLoginTime", formatMinutesAsTime(avgLoginMins),
                "avgBreakMinutes", avgBreakMins,
                "totalWorkMinutes", totalWorkMins
        ));
        res.put("attendancePie", pie);
        res.put("dailyChartData", dailyChartData);
        res.put("rows", rows);
        return res;
    }

    private List<LocalDate> allDatesInRange(LocalDate start, LocalDate end) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            dates.add(d);
        }
        return dates;
    }

    private String formatMinutesAsTime(long minsFromMidnight) {
        if (minsFromMidnight < 0) {
            return "—";
        }
        int total = (int) (minsFromMidnight % 1440);
        LocalTime t = LocalTime.of(total / 60, total % 60);
        return t.format(TIME_12H);
    }

    private String formatMinutesAsHmm(long totalMinutes) {
        long safe = Math.max(0, totalMinutes);
        return (safe / 60) + "." + String.format("%02d", safe % 60);
    }
}
