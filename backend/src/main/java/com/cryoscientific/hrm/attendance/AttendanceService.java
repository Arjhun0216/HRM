package com.cryoscientific.hrm.attendance;

import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.biometric.AttendanceLog;
import com.cryoscientific.hrm.biometric.AttendanceLogRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentStatus;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.cryoscientific.hrm.leave.LeaveRequestRepository;
import com.cryoscientific.hrm.shift.Shift;
import com.cryoscientific.hrm.shift.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceService {

    private static final DateTimeFormatter DEVICE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AttendanceLogRepository attendanceLogRepository;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final EmployeeRepository employeeRepository;
    private final ShiftRepository shiftRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AuditService auditService;
    private final AttendanceCalculator calculator = new AttendanceCalculator();

    @Value("${app.timezone:Asia/Kolkata}")
    private String timezone;

    public ZoneId getOrgZone() {
        return ZoneId.of(timezone);
    }

    /**
     * On startup/redeploy, recalculate today's attendance from raw logs so stale pre-deploy summaries
     * (e.g., an old 3-punch HALF_DAY record) are immediately fixed without waiting for a manual Process Date click.
     * Respects manualOverride records.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void refreshTodayOnStartup() {
        try {
            LocalDate today = LocalDate.now(getOrgZone());
            List<AttendanceDaily> updated = processDate(today);
            log.info("[ATTENDANCE] Refreshed {} active employee record(s) for {} on startup.", updated.size(), today);
        } catch (Exception ex) {
            log.warn("[ATTENDANCE] Startup refresh skipped: {}", ex.getMessage());
        }
    }

    /**
     * Builds/refreshes daily attendance summaries for all active employees on a given org-timezone date.
     * Respects manual overrides (does not overwrite HR-corrected records).
     */
    public List<AttendanceDaily> processDate(LocalDate date) {
        ZoneId zone = getOrgZone();
        boolean isToday = date.equals(LocalDate.now(zone));
        String datePrefix = date.toString();

        // Include logs whose deviceLocalTimeRaw matches this date OR arrived near this date (never miss offline/delayed pushes)
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();
        List<AttendanceLog> recentWindow = attendanceLogRepository.findByServerReceivedAtBetween(
                dayStart.minus(Duration.ofHours(6)),
                dayEnd.plus(Duration.ofHours(18))
        );

        Map<String, AttendanceLog> uniqueLogs = new LinkedHashMap<>();
        for (AttendanceLog entry : recentWindow) {
            if (entry.getId() != null) {
                uniqueLogs.put(entry.getId(), entry);
            }
        }
        // Also scan any delayed logs whose deviceLocalTimeRaw matches this date
        for (AttendanceLog entry : attendanceLogRepository.findAll()) {
            if (entry.getDeviceLocalTimeRaw() != null && entry.getDeviceLocalTimeRaw().trim().startsWith(datePrefix)) {
                if (entry.getId() != null) {
                    uniqueLogs.putIfAbsent(entry.getId(), entry);
                }
            }
        }

        Map<String, List<AttendanceLog>> logsByEmployee = new HashMap<>();
        for (AttendanceLog entry : uniqueLogs.values()) {
            if (entry.getInternalEmployeeId() == null || entry.getInternalEmployeeId().isBlank()) {
                continue;
            }
            Instant punchInstant = resolvePunchTimestamp(entry, zone);
            if (punchInstant == null) {
                continue;
            }
            LocalDate punchLocalDate = punchInstant.atZone(zone).toLocalDate();
            if (!punchLocalDate.equals(date)) {
                continue;
            }
            logsByEmployee.computeIfAbsent(entry.getInternalEmployeeId(), k -> new ArrayList<>()).add(entry);
        }

        Map<String, Shift> shiftMap = shiftRepository.findAll().stream()
                .collect(Collectors.toMap(Shift::getId, s -> s));

        List<LeaveRequest> approvedToday = leaveRequestRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        LeaveRequest.Status.APPROVED, date, date);
        // OD (On Duty) counts as PRESENT; other approved leaves count as ON_LEAVE
        Set<String> onOdEmployeeIds = approvedToday.stream()
                .filter(lr -> lr.getLeaveType() == LeaveRequest.LeaveType.OD)
                .map(LeaveRequest::getInternalEmployeeId)
                .collect(Collectors.toSet());
        Set<String> onLeaveEmployeeIds = approvedToday.stream()
                .filter(lr -> lr.getLeaveType() != LeaveRequest.LeaveType.OD)
                .map(LeaveRequest::getInternalEmployeeId)
                .collect(Collectors.toSet());

        List<Employee> activeEmployees = employeeRepository.findAll().stream()
                .filter(e -> e.getEmploymentStatus() == EmploymentStatus.ACTIVE)
                .toList();

        List<AttendanceDaily> results = new ArrayList<>();
        Instant now = Instant.now();

        for (Employee emp : activeEmployees) {
            Optional<AttendanceDaily> existingOpt = attendanceDailyRepository
                    .findByInternalEmployeeIdAndDate(emp.getEmployeeId(), date);

            if (existingOpt.isPresent() && existingOpt.get().isManualOverride()) {
                results.add(existingOpt.get());
                continue;
            }

            List<AttendanceLog> empLogs = logsByEmployee.getOrDefault(emp.getEmployeeId(), List.of());
            List<Instant> punchTimes = empLogs.stream()
                    .map(l -> resolvePunchTimestamp(l, zone))
                    .filter(Objects::nonNull)
                    .toList();
            List<String> sourceLogIds = empLogs.stream().map(AttendanceLog::getId).toList();
            Shift shift = emp.getShiftId() != null ? shiftMap.get(emp.getShiftId()) : null;
            boolean onLeave = onLeaveEmployeeIds.contains(emp.getEmployeeId());
            boolean onOd = onOdEmployeeIds.contains(emp.getEmployeeId());

            AttendanceCalculator.DailyComputation comp = calculator.calculate(date, punchTimes, shift, onLeave, zone, isToday);
            if (onOd && comp.status() != AttendanceDaily.Status.PRESENT && comp.status() != AttendanceDaily.Status.HALF_DAY) {
                comp = new AttendanceCalculator.DailyComputation(
                        comp.firstCheckIn(),
                        comp.lastCheckOut(),
                        comp.breaks(),
                        comp.totalBreakMinutes(),
                        comp.totalWorkMinutes() > 0 ? comp.totalWorkMinutes() : 510,
                        0,
                        0,
                        comp.punchCount(),
                        AttendanceDaily.Status.PRESENT
                );
            }

            AttendanceDaily daily = existingOpt.orElseGet(() -> AttendanceDaily.builder()
                    .internalEmployeeId(emp.getEmployeeId())
                    .date(date)
                    .build());

            daily.setShiftId(emp.getShiftId());
            daily.setFirstCheckIn(comp.firstCheckIn());
            daily.setLastCheckOut(comp.lastCheckOut());
            daily.setBreaks(comp.breaks());
            daily.setTotalBreakMinutes(comp.totalBreakMinutes());
            daily.setTotalWorkMinutes(comp.totalWorkMinutes());
            daily.setLateMinutes(comp.lateMinutes());
            daily.setEarlyDepartureMinutes(comp.earlyDepartureMinutes());
            daily.setPunchCount(comp.punchCount());
            daily.setStatus(comp.status());
            daily.setSourceLogIds(sourceLogIds);
            daily.setCalculatedAt(now);
            daily.setUpdatedAt(now);

            results.add(attendanceDailyRepository.save(daily));
        }

        return results;
    }

    /**
     * Immediately recalculates a single employee's daily attendance when a fingerprint/face punch arrives.
     * Respects manual HR overrides.
     */
    public void processDateForEmployee(String employeeId, LocalDate date) {
        if (employeeId == null || employeeId.isBlank() || date == null) {
            return;
        }
        Optional<Employee> empOpt = employeeRepository.findByEmployeeId(employeeId);
        if (empOpt.isEmpty()) {
            return;
        }
        Optional<AttendanceDaily> existingOpt = attendanceDailyRepository
                .findByInternalEmployeeIdAndDate(employeeId, date);
        if (existingOpt.isPresent() && existingOpt.get().isManualOverride()) {
            return;
        }

        ZoneId zone = getOrgZone();
        boolean isToday = date.equals(LocalDate.now(zone));
        Employee emp = empOpt.get();

        List<AttendanceLog> empLogs = attendanceLogRepository.findByInternalEmployeeId(employeeId).stream()
                .filter(entry -> {
                    Instant ts = resolvePunchTimestamp(entry, zone);
                    return ts != null && ts.atZone(zone).toLocalDate().equals(date);
                })
                .toList();

        List<Instant> punchTimes = empLogs.stream()
                .map(l -> resolvePunchTimestamp(l, zone))
                .filter(Objects::nonNull)
                .toList();
        List<String> sourceLogIds = empLogs.stream().map(AttendanceLog::getId).toList();
        Shift shift = emp.getShiftId() != null ? shiftRepository.findById(emp.getShiftId()).orElse(null) : null;
        List<LeaveRequest> approvedForEmp = leaveRequestRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        LeaveRequest.Status.APPROVED, date, date)
                .stream()
                .filter(lr -> employeeId.equals(lr.getInternalEmployeeId()))
                .toList();
        boolean onOd = approvedForEmp.stream().anyMatch(lr -> lr.getLeaveType() == LeaveRequest.LeaveType.OD);
        boolean onLeave = approvedForEmp.stream().anyMatch(lr -> lr.getLeaveType() != LeaveRequest.LeaveType.OD);

        AttendanceCalculator.DailyComputation comp = calculator.calculate(date, punchTimes, shift, onLeave, zone, isToday);
        if (onOd && comp.status() != AttendanceDaily.Status.PRESENT && comp.status() != AttendanceDaily.Status.HALF_DAY) {
            comp = new AttendanceCalculator.DailyComputation(
                    comp.firstCheckIn(),
                    comp.lastCheckOut(),
                    comp.breaks(),
                    comp.totalBreakMinutes(),
                    comp.totalWorkMinutes() > 0 ? comp.totalWorkMinutes() : 510,
                    0,
                    0,
                    comp.punchCount(),
                    AttendanceDaily.Status.PRESENT
            );
        }
        Instant now = Instant.now();

        AttendanceDaily daily = existingOpt.orElseGet(() -> AttendanceDaily.builder()
                .internalEmployeeId(employeeId)
                .date(date)
                .build());

        daily.setShiftId(emp.getShiftId());
        daily.setFirstCheckIn(comp.firstCheckIn());
        daily.setLastCheckOut(comp.lastCheckOut());
        daily.setBreaks(comp.breaks());
        daily.setTotalBreakMinutes(comp.totalBreakMinutes());
        daily.setTotalWorkMinutes(comp.totalWorkMinutes());
        daily.setLateMinutes(comp.lateMinutes());
        daily.setEarlyDepartureMinutes(comp.earlyDepartureMinutes());
        daily.setPunchCount(comp.punchCount());
        daily.setStatus(comp.status());
        daily.setSourceLogIds(sourceLogIds);
        daily.setCalculatedAt(now);
        daily.setUpdatedAt(now);
        attendanceDailyRepository.save(daily);
    }

    public AttendanceDaily overrideDaily(String id,
                                         AttendanceDaily.Status status,
                                         Instant firstCheckIn,
                                         Instant lastCheckOut,
                                         String note,
                                         UserPrincipal actor) {
        AttendanceDaily daily = attendanceDailyRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Attendance record not found: " + id));
        if (note == null || note.isBlank()) {
            throw ApiException.badRequest("An override reason note is required for audit trail.");
        }

        String previousStatus = daily.getStatus() != null ? daily.getStatus().name() : "NONE";
        daily.setStatus(status);
        daily.setFirstCheckIn(firstCheckIn);
        daily.setLastCheckOut(lastCheckOut);
        if (firstCheckIn != null && lastCheckOut != null && lastCheckOut.isAfter(firstCheckIn)) {
            daily.setTotalWorkMinutes(Duration.between(firstCheckIn, lastCheckOut).toMinutes());
        }
        daily.setManualOverride(true);
        daily.setOverrideNote(note.trim());
        daily.setOverrideByEmail(actor.email());
        daily.setUpdatedAt(Instant.now());

        AttendanceDaily saved = attendanceDailyRepository.save(daily);
        auditService.record(actor, "ATTENDANCE_OVERRIDDEN", "attendance_daily", saved.getId(), Map.of(
                "employeeId", saved.getInternalEmployeeId(),
                "date", saved.getDate().toString(),
                "previousStatus", previousStatus,
                "newStatus", status.name(),
                "note", note.trim()
        ));
        return saved;
    }

    private Instant resolvePunchTimestamp(AttendanceLog entry, ZoneId zone) {
        String raw = entry.getDeviceLocalTimeRaw();
        if (raw != null && !raw.isBlank()) {
            String normalized = raw.trim().replace('T', ' ');
            try {
                LocalDateTime ldt = LocalDateTime.parse(normalized, DEVICE_TIME_FMT);
                return ldt.atZone(zone).toInstant();
            } catch (Exception ignored) {
                try {
                    return Instant.parse(raw.trim());
                } catch (Exception ignored2) {
                    // Fall back to serverReceivedAt only if deviceLocalTimeRaw format wasn't standard
                }
            }
        }
        return entry.getServerReceivedAt();
    }
}
