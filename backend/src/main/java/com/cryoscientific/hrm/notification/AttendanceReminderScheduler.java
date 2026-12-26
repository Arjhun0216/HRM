package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentStatus;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.cryoscientific.hrm.leave.LeaveRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Daily 9:45 AM IST attendance reminder.
 * Sends a push notification to active employees who have NOT logged in yet and are NOT on approved leave / OD.
 * Skips Sundays and Christmas (Dec 25).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceReminderScheduler {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceDailyRepository attendanceDailyRepository;
    private final AttendanceService attendanceService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final PushNotificationService pushNotificationService;

    @Value("${app.notifications.login-reminder-enabled:true}")
    private boolean reminderEnabled;

    private final AtomicReference<LocalDate> lastSentDate = new AtomicReference<>();

    @Scheduled(cron = "0 45 9 * * MON-SAT", zone = "${app.timezone:Asia/Kolkata}")
    public void runDaily945Reminder() {
        if (!reminderEnabled) {
            return;
        }
        ZoneId zone = attendanceService.getOrgZone();
        LocalDate today = LocalDate.now(zone);
        sendMissingLoginReminders(today);
    }

    /**
     * Checks active employees for the given date and sends login/leave reminders to those with no check-in yet.
     * Returns the count of reminders dispatched (used by unit tests as well).
     */
    public int sendMissingLoginReminders(LocalDate today) {
        if (today == null || today.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return 0;
        }
        // Skip Christmas holiday (Dec 25)
        if (today.getMonth() == Month.DECEMBER && today.getDayOfMonth() == 25) {
            return 0;
        }
        // Guard against duplicate execution on the same calendar date
        LocalDate prev = lastSentDate.get();
        if (today.equals(prev)) {
            return 0;
        }

        try {
            // Ensure today's attendance_daily reflects any punches that just arrived
            attendanceService.processDate(today);
        } catch (Exception ex) {
            log.warn("[REMINDER] Could not refresh attendance before 9:45 AM check: {}", ex.getMessage());
        }

        Set<String> loggedInEmpIds = attendanceDailyRepository.findByDate(today).stream()
                .filter(d -> d.getFirstCheckIn() != null
                        || d.getStatus() == AttendanceDaily.Status.PRESENT
                        || d.getStatus() == AttendanceDaily.Status.HALF_DAY
                        || d.getStatus() == AttendanceDaily.Status.ON_LEAVE)
                .map(AttendanceDaily::getInternalEmployeeId)
                .collect(Collectors.toSet());

        Set<String> onApprovedLeaveOrOd = leaveRequestRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        LeaveRequest.Status.APPROVED, today, today)
                .stream()
                .map(LeaveRequest::getInternalEmployeeId)
                .collect(Collectors.toSet());

        List<Employee> activeEmployees = employeeRepository.findAll().stream()
                .filter(e -> e.getEmploymentStatus() == EmploymentStatus.ACTIVE)
                .filter(e -> e.getEmployeeId() != null && !e.getEmployeeId().isBlank())
                .toList();

        int reminded = 0;
        for (Employee emp : activeEmployees) {
            String empId = emp.getEmployeeId();
            if (loggedInEmpIds.contains(empId) || onApprovedLeaveOrOd.contains(empId)) {
                continue;
            }
            boolean isTeamLead = departmentRepository.existsByHeadEmployeeId(empId);
            pushNotificationService.notifyMissingLoginReminder(empId, isTeamLead);
            reminded++;
        }

        lastSentDate.set(today);
        log.info("[REMINDER] 9:45 AM check complete for {}: sent {} login/leave reminder(s).", today, reminded);
        return reminded;
    }
}
