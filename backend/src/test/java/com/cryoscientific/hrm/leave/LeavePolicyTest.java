package com.cryoscientific.hrm.leave;

import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmploymentType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeavePolicyTest {

    @SuppressWarnings("unchecked")
    private Map<String, Object> findBalance(Map<String, Object> summary, String type) {
        return ((List<Map<String, Object>>) summary.get("balances")).stream()
                .filter(b -> type.equals(b.get("leaveType")))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void computesMarchToFebLeaveYearCorrectly() {
        assertThat(LeavePolicy.leaveYearLabel(LocalDate.of(2026, 12, 21))).isEqualTo("2026-27");
        assertThat(LeavePolicy.leaveYearStart(LocalDate.of(2027, 2, 15))).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(LeavePolicy.leaveYearEnd(LocalDate.of(2027, 2, 15))).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(LeavePolicy.leaveYearLabel(LocalDate.of(2027, 3, 1))).isEqualTo("2027-28");
    }

    @Test
    void fullTimeGets2CasualPerMonth10SickPerYearAnd2WfhPerWeek() {
        Employee emp = Employee.builder()
                .employeeId("CSS-001")
                .employmentType(EmploymentType.FULL_TIME)
                .designation("Engineer")
                .build();

        List<LeaveRequest> reqs = List.of(
                // Earlier month casual leave should NOT reduce December's 2-day monthly allowance
                LeaveRequest.builder().leaveType(LeaveRequest.LeaveType.CASUAL)
                        .startDate(LocalDate.of(2026, 4, 1)).endDate(LocalDate.of(2026, 4, 3))
                        .status(LeaveRequest.Status.APPROVED).build(),
                LeaveRequest.builder().leaveType(LeaveRequest.LeaveType.CASUAL)
                        .startDate(LocalDate.of(2026, 12, 10)).endDate(LocalDate.of(2026, 12, 10))
                        .status(LeaveRequest.Status.APPROVED).build(),
                LeaveRequest.builder().leaveType(LeaveRequest.LeaveType.SICK)
                        .startDate(LocalDate.of(2026, 5, 10)).endDate(LocalDate.of(2026, 5, 11))
                        .status(LeaveRequest.Status.PENDING).build(),
                LeaveRequest.builder().leaveType(LeaveRequest.LeaveType.WFH)
                        .startDate(LocalDate.of(2026, 12, 21)).endDate(LocalDate.of(2026, 12, 21))
                        .status(LeaveRequest.Status.APPROVED).build()
        );

        Map<String, Object> summary = LeavePolicy.computeSummary(emp, reqs, LocalDate.of(2026, 12, 21));
        assertThat(summary.get("wfhEligible")).isEqualTo(true);
        assertThat(findBalance(summary, "CASUAL").get("allocated")).isEqualTo(2.0);
        assertThat(findBalance(summary, "CASUAL").get("available")).isEqualTo(1.0);
        assertThat(findBalance(summary, "SICK").get("available")).isEqualTo(8.0);
        assertThat(findBalance(summary, "WFH").get("available")).isEqualTo(1.0);
    }

    @Test
    void traineeInternIsNotEligibleForWfh() {
        Employee trainee = Employee.builder()
                .employeeId("EEE-017")
                .employmentType(EmploymentType.FULL_TIME)
                .designation("Trainee")
                .build();

        Map<String, Object> summary = LeavePolicy.computeSummary(trainee, List.of(), LocalDate.of(2026, 12, 21));
        assertThat(summary.get("wfhEligible")).isEqualTo(false);
        assertThat(findBalance(summary, "CASUAL").get("allocated")).isEqualTo(2.0);
        assertThat(findBalance(summary, "SICK").get("allocated")).isEqualTo(10.0);
        assertThat(findBalance(summary, "WFH").get("eligible")).isEqualTo(false);
        assertThat(findBalance(summary, "WFH").get("available")).isEqualTo(0.0);
    }

    @Test
    void customEmployeeQuotasOverridePolicyDefaults() {
        Employee emp = Employee.builder()
                .employeeId("EEE-099")
                .employmentType(EmploymentType.INTERN)
                .designation("Intern")
                .casualMonthlyQuota(4.0)
                .sickYearlyQuota(14.0)
                .wfhWeeklyQuota(1.0)
                .build();

        Map<String, Object> summary = LeavePolicy.computeSummary(emp, List.of(), LocalDate.of(2026, 12, 21));
        assertThat(summary.get("wfhEligible")).isEqualTo(true);
        assertThat(findBalance(summary, "CASUAL").get("allocated")).isEqualTo(4.0);
        assertThat(findBalance(summary, "CASUAL").get("custom")).isEqualTo(true);
        assertThat(findBalance(summary, "SICK").get("allocated")).isEqualTo(14.0);
        assertThat(findBalance(summary, "SICK").get("custom")).isEqualTo(true);
        assertThat(findBalance(summary, "WFH").get("allocated")).isEqualTo(1.0);
        assertThat(findBalance(summary, "WFH").get("custom")).isEqualTo(true);
    }

    @Test
    void halfDayAndPendingManagerCountProperlyInBalance() {
        Employee emp = Employee.builder()
                .employeeId("CSS-002")
                .employmentType(EmploymentType.FULL_TIME)
                .designation("Engineer")
                .build();

        List<LeaveRequest> reqs = List.of(
                LeaveRequest.builder()
                        .leaveType(LeaveRequest.LeaveType.CASUAL)
                        .durationType(LeaveRequest.DurationType.HALF_DAY)
                        .startDate(LocalDate.of(2026, 12, 10))
                        .endDate(LocalDate.of(2026, 12, 10))
                        .status(LeaveRequest.Status.PENDING_MANAGER)
                        .build()
        );

        Map<String, Object> summary = LeavePolicy.computeSummary(emp, reqs, LocalDate.of(2026, 12, 26));
        assertThat(findBalance(summary, "CASUAL").get("pending")).isEqualTo(0.5);
        assertThat(findBalance(summary, "CASUAL").get("available")).isEqualTo(1.5);
    }
}
