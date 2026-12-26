package com.cryoscientific.hrm.leave;

import com.cryoscientific.hrm.attendance.AttendanceDaily;
import com.cryoscientific.hrm.attendance.AttendanceDailyRepository;
import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.audit.AuditLog;
import com.cryoscientific.hrm.audit.AuditLogRepository;
import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.User;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.biometric.AttendanceLogRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.department.DepartmentService;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import com.cryoscientific.hrm.employee.EmploymentType;
import com.cryoscientific.hrm.notification.DeviceTokenRepository;
import com.cryoscientific.hrm.notification.PushNotificationService;
import com.cryoscientific.hrm.shift.ShiftRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure JDK-proxy test (no Mockito byte-buddy agent needed) verifying that:
 *  - Team Leads (DEPARTMENT_HEAD) can raise leave requests.
 *  - Team Lead leave requests can only be approved/rejected by HR_ADMIN.
 *  - Team Leads can still approve regular employees' leave requests in their department.
 */
class LeaveControllerApprovalTest {

    private Map<String, LeaveRequest> leaveStore;
    private Map<String, Employee> empStore;
    private Map<String, User> userStore;
    private Map<String, Department> deptStore;
    private List<AttendanceDaily> savedAttendance;
    private LeaveController controller;

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
    }

    @BeforeEach
    void setUp() {
        leaveStore = new LinkedHashMap<>();
        empStore = new LinkedHashMap<>();
        userStore = new LinkedHashMap<>();
        deptStore = new LinkedHashMap<>();
        savedAttendance = new ArrayList<>();

        empStore.put("TL-01", Employee.builder().employeeId("TL-01").fullName("Lead One").departmentId("dept-1").employmentType(EmploymentType.FULL_TIME).build());
        empStore.put("TL-02", Employee.builder().employeeId("TL-02").fullName("Lead Two").departmentId("dept-2").employmentType(EmploymentType.FULL_TIME).build());
        empStore.put("EMP-01", Employee.builder().employeeId("EMP-01").fullName("Emp One").departmentId("dept-1").employmentType(EmploymentType.FULL_TIME).build());

        userStore.put("TL-01", User.builder().employeeId("TL-01").role(Role.DEPARTMENT_HEAD).build());
        userStore.put("TL-02", User.builder().employeeId("TL-02").role(Role.DEPARTMENT_HEAD).build());
        userStore.put("EMP-01", User.builder().employeeId("EMP-01").role(Role.EMPLOYEE).build());

        deptStore.put("dept-1", Department.builder().id("dept-1").code("ENG").name("Engineering").headEmployeeId("TL-01").build());
        deptStore.put("dept-2", Department.builder().id("dept-2").code("OPS").name("Ops").headEmployeeId("TL-02").build());

        LeaveRequestRepository leaveRepo = proxy(LeaveRequestRepository.class, (p, m, a) -> switch (m.getName()) {
            case "save" -> {
                LeaveRequest lr = (LeaveRequest) a[0];
                if (lr.getId() == null) lr.setId("lr-" + (leaveStore.size() + 1));
                leaveStore.put(lr.getId(), lr);
                yield lr;
            }
            case "findById" -> Optional.ofNullable(leaveStore.get((String) a[0]));
            case "findByInternalEmployeeIdOrderByCreatedAtDesc" -> leaveStore.values().stream()
                    .filter(lr -> a[0].equals(lr.getInternalEmployeeId())).toList();
            case "findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual" -> leaveStore.values().stream()
                    .filter(lr -> lr.getStatus() == a[0]
                            && !lr.getStartDate().isAfter((LocalDate) a[1])
                            && !lr.getEndDate().isBefore((LocalDate) a[2])).toList();
            default -> null;
        });

        EmployeeRepository empRepo = proxy(EmployeeRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByEmployeeId" -> Optional.ofNullable(empStore.get((String) a[0]));
            case "findAll" -> new ArrayList<>(empStore.values());
            case "save" -> {
                Employee e = (Employee) a[0];
                empStore.put(e.getEmployeeId(), e);
                yield e;
            }
            default -> null;
        });

        UserRepository userRepo = proxy(UserRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByEmployeeId" -> Optional.ofNullable(userStore.get((String) a[0]));
            default -> null;
        });

        DepartmentRepository deptRepo = proxy(DepartmentRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.ofNullable(deptStore.get((String) a[0]));
            case "existsByHeadEmployeeId" -> deptStore.values().stream().anyMatch(d -> a[0].equals(d.getHeadEmployeeId()));
            case "findByHeadEmployeeId" -> deptStore.values().stream().filter(d -> a[0].equals(d.getHeadEmployeeId())).toList();
            case "findAll" -> new ArrayList<>(deptStore.values());
            default -> null;
        });

        AttendanceLogRepository logRepo = proxy(AttendanceLogRepository.class, (p, m, a) -> List.of());
        AttendanceDailyRepository dailyRepo = proxy(AttendanceDailyRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByInternalEmployeeIdAndDate" -> Optional.empty();
            case "save" -> {
                AttendanceDaily d = (AttendanceDaily) a[0];
                savedAttendance.add(d);
                yield d;
            }
            default -> null;
        });
        ShiftRepository shiftRepo = proxy(ShiftRepository.class, (p, m, a) -> Optional.empty());
        AuditLogRepository auditRepo = proxy(AuditLogRepository.class, (p, m, a) -> switch (m.getName()) {
            case "save" -> (AuditLog) a[0];
            default -> null;
        });

        DepartmentService departmentService = new DepartmentService(deptRepo, empRepo, userRepo);
        AuditService auditService = new AuditService(auditRepo);
        AttendanceService attendanceService = new AttendanceService(logRepo, dailyRepo, empRepo, shiftRepo, leaveRepo, auditService);
        ReflectionTestUtils.setField(attendanceService, "timezone", "Asia/Kolkata");

        DeviceTokenRepository tokenRepo = proxy(DeviceTokenRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByRole", "findByRoleAndDepartmentId", "findByEmployeeId", "findByEmployeeIdIn", "findAll" -> List.of();
            default -> null;
        });
        PushNotificationService pushService = new PushNotificationService(tokenRepo, deptRepo);

        controller = new LeaveController(leaveRepo, empRepo, deptRepo, userRepo, departmentService, attendanceService, auditService, pushService);
    }

    @Test
    void teamLeadCanRaiseLeaveRequest() {
        UserPrincipal tl = new UserPrincipal("u-tl", "tl1", "tl@cryo.com", Role.DEPARTMENT_HEAD, "TL-01");
        LocalDate day = LocalDate.of(2026, 12, 28);
        var resp = controller.apply(tl, new LeaveController.ApplyLeaveRequest(
                LeaveRequest.LeaveType.CASUAL, day, day, "Personal work", null, null, null));

        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals("TL-01", resp.getBody().getInternalEmployeeId());
        assertEquals(LeaveRequest.Status.PENDING_MANAGER, resp.getBody().getStatus());
    }

    @Test
    void teamLeadCannotApproveOwnLeaveRequest() {
        UserPrincipal tl = new UserPrincipal("u-tl", "tl1", "tl@cryo.com", Role.DEPARTMENT_HEAD, "TL-01");
        leaveStore.put("lr-1", LeaveRequest.builder()
                .id("lr-1").internalEmployeeId("TL-01").status(LeaveRequest.Status.PENDING)
                .startDate(LocalDate.of(2026, 12, 28)).endDate(LocalDate.of(2026, 12, 28)).totalDays(1).build());

        ApiException ex = assertThrows(ApiException.class, () -> controller.approve("lr-1", null, tl));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals(LeaveRequest.Status.PENDING, leaveStore.get("lr-1").getStatus());
    }

    @Test
    void anotherTeamLeadCannotRejectTeamLeadLeaveRequest() {
        UserPrincipal otherTl = new UserPrincipal("u-tl2", "tl2", "tl2@cryo.com", Role.DEPARTMENT_HEAD, "TL-02");
        leaveStore.put("lr-1", LeaveRequest.builder()
                .id("lr-1").internalEmployeeId("TL-01").status(LeaveRequest.Status.PENDING)
                .startDate(LocalDate.of(2026, 12, 28)).endDate(LocalDate.of(2026, 12, 28)).totalDays(1).build());

        ApiException ex = assertThrows(ApiException.class, () -> controller.reject("lr-1", null, otherTl));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals(LeaveRequest.Status.PENDING, leaveStore.get("lr-1").getStatus());
    }

    @Test
    void twoStepApprovalTeamLeadThenManager() {
        UserPrincipal tl = new UserPrincipal("u-tl", "tl1", "tl@cryo.com", Role.DEPARTMENT_HEAD, "TL-01");
        UserPrincipal mgr = new UserPrincipal("u-mgr", "mgr1", "mgr@cryo.com", Role.MANAGER, "MGR-01");
        leaveStore.put("lr-2", LeaveRequest.builder()
                .id("lr-2").internalEmployeeId("EMP-01").status(LeaveRequest.Status.PENDING)
                .startDate(LocalDate.of(2026, 12, 28)).endDate(LocalDate.of(2026, 12, 28)).totalDays(1).build());

        // Step 1: Team Leader approves -> moves to PENDING_MANAGER (not final APPROVED yet)
        LeaveRequest afterStep1 = controller.approve("lr-2", new LeaveController.ReviewRequest("TL OK"), tl);
        assertEquals(LeaveRequest.Status.PENDING_MANAGER, afterStep1.getStatus());
        assertEquals("tl@cryo.com", afterStep1.getTeamLeadApprovedByEmail());

        // Team Leader cannot approve Step 2
        ApiException tlStep2 = assertThrows(ApiException.class, () ->
                controller.approve("lr-2", new LeaveController.ReviewRequest("Again"), tl));
        assertEquals(HttpStatus.BAD_REQUEST, tlStep2.getStatus());

        // Step 2: Manager gives final approval -> APPROVED
        LeaveRequest finalSaved = controller.approve("lr-2", new LeaveController.ReviewRequest("Mgr OK"), mgr);
        assertEquals(LeaveRequest.Status.APPROVED, finalSaved.getStatus());
        assertEquals("mgr@cryo.com", finalSaved.getManagerApprovedByEmail());
        assertEquals(1, savedAttendance.size());
    }

    @Test
    void employeeCanApplyHalfDayLeaveWithTiming() {
        UserPrincipal emp = new UserPrincipal("u-emp", "emp1", "emp@cryo.com", Role.EMPLOYEE, "EMP-01");
        LocalDate day = LocalDate.of(2026, 12, 29);
        var resp = controller.apply(emp, new LeaveController.ApplyLeaveRequest(
                LeaveRequest.LeaveType.CASUAL, day, day, "Clinic visit",
                LeaveRequest.DurationType.HALF_DAY, "09:30", "13:30"));

        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals(0.5, resp.getBody().getTotalDays());
        assertEquals(LeaveRequest.DurationType.HALF_DAY, resp.getBody().getDurationType());
        assertEquals("09:30", resp.getBody().getHalfDayStartTime());
        assertEquals("13:30", resp.getBody().getHalfDayEndTime());
        assertEquals(LeaveRequest.Status.PENDING, resp.getBody().getStatus());
    }

    @Test
    void adminCanApproveTeamLeadLeaveRequest() {
        UserPrincipal admin = new UserPrincipal("u-admin", "hr", "hr@cryo.com", Role.HR_ADMIN, null);
        leaveStore.put("lr-1", LeaveRequest.builder()
                .id("lr-1").internalEmployeeId("TL-01").status(LeaveRequest.Status.PENDING)
                .startDate(LocalDate.of(2026, 12, 28)).endDate(LocalDate.of(2026, 12, 28)).totalDays(1).build());

        LeaveRequest saved = controller.approve("lr-1", new LeaveController.ReviewRequest("OK"), admin);
        assertEquals(LeaveRequest.Status.APPROVED, saved.getStatus());
        assertEquals("hr@cryo.com", saved.getReviewedByEmail());
        assertEquals(1, savedAttendance.size());
    }

    @Test
    void teamLeadCanUpdateGrantedLeavesForOwnDepartmentMemberOnly() {
        UserPrincipal tl = new UserPrincipal("u-tl", "tl1", "tl@cryo.com", Role.DEPARTMENT_HEAD, "TL-01");
        UserPrincipal admin = new UserPrincipal("u-admin", "hr", "hr@cryo.com", Role.HR_ADMIN, null);

        var updated = controller.updateEmployeeQuota("EMP-01",
                new LeaveController.UpdateLeaveQuotaRequest(4.0, 12.0, 1.0), tl);
        assertEquals(4.0, empStore.get("EMP-01").getCasualMonthlyQuota());
        assertEquals(12.0, empStore.get("EMP-01").getSickYearlyQuota());
        assertEquals(1.0, empStore.get("EMP-01").getWfhWeeklyQuota());
        assertNotNull(updated.get("customQuotas"));

        ApiException selfEx = assertThrows(ApiException.class, () ->
                controller.updateEmployeeQuota("TL-01", new LeaveController.UpdateLeaveQuotaRequest(5.0, null, null), tl));
        assertEquals(HttpStatus.FORBIDDEN, selfEx.getStatus());

        controller.updateEmployeeQuota("TL-01", new LeaveController.UpdateLeaveQuotaRequest(3.0, null, null), admin);
        assertEquals(3.0, empStore.get("TL-01").getCasualMonthlyQuota());
    }
}
