package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.audit.AuditLogRepository;
import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.biometric.AttendanceLogRepository;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentStatus;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.cryoscientific.hrm.leave.LeaveRequestRepository;
import com.cryoscientific.hrm.shift.ShiftRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pure JDK-proxy test verifying 9:45 AM missing-login reminder targeting:
 *  - Skips employees already logged in today.
 *  - Skips employees on approved leave or OD.
 *  - Skips Sundays and Christmas (Dec 25).
 *  - Reminds active employees with no punch yet (and never double-sends the same day).
 */
class AttendanceReminderSchedulerTest {

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
    }

    @Test
    void remindsOnlyUnloggedActiveEmployeesAndSkipsHolidaysAndDuplicates() {
        LocalDate thursday = LocalDate.of(2026, 12, 24);
        LocalDate christmas = LocalDate.of(2026, 12, 25);
        LocalDate sunday = LocalDate.of(2026, 12, 27);

        List<Employee> employees = List.of(
                Employee.builder().employeeId("E-IN").fullName("Logged In").employmentStatus(EmploymentStatus.ACTIVE).build(),
                Employee.builder().employeeId("E-LEAVE").fullName("On Leave").employmentStatus(EmploymentStatus.ACTIVE).build(),
                Employee.builder().employeeId("E-OD").fullName("On OD").employmentStatus(EmploymentStatus.ACTIVE).build(),
                Employee.builder().employeeId("E-MISS").fullName("Not Logged In").employmentStatus(EmploymentStatus.ACTIVE).build(),
                Employee.builder().employeeId("E-OFF").fullName("Inactive").employmentStatus(EmploymentStatus.INACTIVE).build()
        );

        List<AttendanceDaily> dailies = List.of(
                AttendanceDaily.builder().internalEmployeeId("E-IN").date(thursday).firstCheckIn(Instant.now()).status(AttendanceDaily.Status.PRESENT).build()
        );

        List<LeaveRequest> leaves = List.of(
                LeaveRequest.builder().internalEmployeeId("E-LEAVE").leaveType(LeaveRequest.LeaveType.CASUAL).status(LeaveRequest.Status.APPROVED).startDate(thursday).endDate(thursday).build(),
                LeaveRequest.builder().internalEmployeeId("E-OD").leaveType(LeaveRequest.LeaveType.OD).status(LeaveRequest.Status.APPROVED).startDate(thursday).endDate(thursday).build()
        );

        EmployeeRepository empRepo = proxy(EmployeeRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findAll" -> employees;
            default -> Optional.empty();
        });
        DepartmentRepository deptRepo = proxy(DepartmentRepository.class, (p, m, a) -> switch (m.getName()) {
            case "existsByHeadEmployeeId" -> false;
            default -> List.of();
        });
        AttendanceDailyRepository dailyRepo = proxy(AttendanceDailyRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByDate" -> dailies;
            case "findByInternalEmployeeIdAndDate" -> dailies.stream()
                    .filter(d -> a[0].equals(d.getInternalEmployeeId())).findFirst();
            case "save" -> a[0];
            default -> List.of();
        });
        LeaveRequestRepository leaveRepo = proxy(LeaveRequestRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual" -> leaves;
            default -> List.of();
        });
        com.cryoscientific.hrm.biometric.AttendanceLog eInPunch = com.cryoscientific.hrm.biometric.AttendanceLog.builder()
                .id("log-1")
                .internalEmployeeId("E-IN")
                .deviceLocalTimeRaw("2026-12-24 09:05:00")
                .serverReceivedAt(Instant.now())
                .build();
        AttendanceLogRepository logRepo = proxy(AttendanceLogRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByServerReceivedAtBetween", "findAll" -> List.of(eInPunch);
            default -> List.of();
        });
        ShiftRepository shiftRepo = proxy(ShiftRepository.class, (p, m, a) -> List.of());
        AuditLogRepository auditRepo = proxy(AuditLogRepository.class, (p, m, a) -> a[0]);
        DeviceTokenRepository tokenRepo = proxy(DeviceTokenRepository.class, (p, m, a) -> List.of());

        AttendanceService attService = new AttendanceService(logRepo, dailyRepo, empRepo, shiftRepo, leaveRepo, new AuditService(auditRepo));
        ReflectionTestUtils.setField(attService, "timezone", "Asia/Kolkata");

        List<String> remindedIds = new ArrayList<>();
        PushNotificationService capturingPush = new PushNotificationService(tokenRepo, deptRepo) {
            @Override
            public void notifyMissingLoginReminder(String employeeId, boolean isTeamLead) {
                remindedIds.add(employeeId);
            }
        };

        AttendanceReminderScheduler scheduler = new AttendanceReminderScheduler(
                empRepo, deptRepo, dailyRepo, attService, leaveRepo, capturingPush);
        ReflectionTestUtils.setField(scheduler, "reminderEnabled", true);

        // Skips Christmas and Sunday
        assertEquals(0, scheduler.sendMissingLoginReminders(christmas));
        assertEquals(0, scheduler.sendMissingLoginReminders(sunday));

        // On Thursday: reminds ONLY E-MISS
        assertEquals(1, scheduler.sendMissingLoginReminders(thursday));
        assertEquals(List.of("E-MISS"), remindedIds);

        // Never double-sends on the same date
        assertEquals(0, scheduler.sendMissingLoginReminders(thursday));
    }
}
