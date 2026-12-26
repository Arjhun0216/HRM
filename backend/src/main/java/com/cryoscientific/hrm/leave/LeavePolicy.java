package com.cryoscientific.hrm.leave;

import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmploymentType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * CryoScientific Systems Leave Policy (March 1 -> February 28/29 leave year):
 *  - Full-Time:        CASUAL = 2/month (24/year), SICK = 10/year, WFH = 2/week (Mon-Sun)
 *  - Trainee / Intern: CASUAL = 2/month (24/year), SICK = 10/year, WFH = 0 (not eligible)
 */
public final class LeavePolicy {

    public static final double CASUAL_MONTHLY_LIMIT = 2.0;
    public static final double CASUAL_YEARLY_LIMIT = 24.0;
    public static final double SICK_YEARLY_LIMIT = 10.0;
    public static final double WFH_WEEKLY_LIMIT_FULL_TIME = 2.0;
    private static final DateTimeFormatter MONTH_LABEL_FMT = DateTimeFormatter.ofPattern("MMM yyyy");

    private LeavePolicy() {}

    public static boolean isTraineeOrIntern(Employee emp) {
        if (emp == null) {
            return false;
        }
        if (emp.getEmploymentType() == EmploymentType.INTERN) {
            return true;
        }
        String des = emp.getDesignation() == null ? "" : emp.getDesignation().toLowerCase(Locale.ROOT);
        return des.contains("trainee") || des.contains("intern");
    }

    public static LocalDate leaveYearStart(LocalDate date) {
        return date.getMonthValue() >= 3
                ? LocalDate.of(date.getYear(), 3, 1)
                : LocalDate.of(date.getYear() - 1, 3, 1);
    }

    public static LocalDate leaveYearEnd(LocalDate date) {
        return leaveYearStart(date).plusYears(1).minusDays(1);
    }

    public static String leaveYearLabel(LocalDate date) {
        LocalDate start = leaveYearStart(date);
        int endYrShort = (start.getYear() + 1) % 100;
        return start.getYear() + "-" + String.format("%02d", endYrShort);
    }

    public static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static LocalDate weekEnd(LocalDate date) {
        return date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    public static Map<String, Object> computeSummary(Employee emp, List<LeaveRequest> empRequests, LocalDate refDate) {
        boolean trainee = isTraineeOrIntern(emp);
        LocalDate yrStart = leaveYearStart(refDate);
        LocalDate yrEnd = leaveYearEnd(refDate);
        LocalDate monthStart = refDate.withDayOfMonth(1);
        LocalDate monthEnd = refDate.withDayOfMonth(refDate.lengthOfMonth());
        String monthLabel = refDate.format(MONTH_LABEL_FMT);
        LocalDate wkStart = weekStart(refDate);
        LocalDate wkEnd = weekEnd(refDate);

        double casualUsed = 0, casualPending = 0;
        double sickUsed = 0, sickPending = 0;
        double wfhUsed = 0, wfhPending = 0;

        for (LeaveRequest lr : empRequests) {
            if (lr.getStatus() != LeaveRequest.Status.APPROVED
                    && lr.getStatus() != LeaveRequest.Status.PENDING
                    && lr.getStatus() != LeaveRequest.Status.PENDING_MANAGER) {
                continue;
            }
            if (lr.getStartDate() == null || lr.getEndDate() == null) {
                continue;
            }
            boolean isApproved = lr.getStatus() == LeaveRequest.Status.APPROVED;
            boolean isHalfDay = lr.getDurationType() == LeaveRequest.DurationType.HALF_DAY;

            if (lr.getLeaveType() == LeaveRequest.LeaveType.CASUAL) {
                double overlap = effectiveDays(lr, monthStart, monthEnd, isHalfDay);
                if (isApproved) casualUsed += overlap; else casualPending += overlap;
            } else if (lr.getLeaveType() == LeaveRequest.LeaveType.SICK) {
                double overlap = effectiveDays(lr, yrStart, yrEnd, isHalfDay);
                if (isApproved) sickUsed += overlap; else sickPending += overlap;
            } else if (lr.getLeaveType() == LeaveRequest.LeaveType.WFH) {
                double overlap = effectiveDays(lr, wkStart, wkEnd, isHalfDay);
                if (isApproved) wfhUsed += overlap; else wfhPending += overlap;
            }
        }

        double defaultCasual = CASUAL_MONTHLY_LIMIT;
        double defaultSick = SICK_YEARLY_LIMIT;
        double defaultWfh = trainee ? 0.0 : WFH_WEEKLY_LIMIT_FULL_TIME;

        boolean hasCustomCasual = emp != null && emp.getCasualMonthlyQuota() != null;
        boolean hasCustomSick = emp != null && emp.getSickYearlyQuota() != null;
        boolean hasCustomWfh = emp != null && emp.getWfhWeeklyQuota() != null;

        double casualAllocated = hasCustomCasual ? Math.max(0.0, emp.getCasualMonthlyQuota()) : defaultCasual;
        double sickAllocated = hasCustomSick ? Math.max(0.0, emp.getSickYearlyQuota()) : defaultSick;
        double wfhAllocated = hasCustomWfh ? Math.max(0.0, emp.getWfhWeeklyQuota()) : defaultWfh;
        boolean wfhEligible = hasCustomWfh ? wfhAllocated > 0.0 : !trainee;

        List<Map<String, Object>> balances = new ArrayList<>();
        balances.add(balanceRow("CASUAL", "Casual Leave", "Monthly (" + monthLabel + ")", casualAllocated, defaultCasual, hasCustomCasual, casualUsed, casualPending, true));
        balances.add(balanceRow("SICK", "Sick Leave", "Yearly (Mar–Feb)", sickAllocated, defaultSick, hasCustomSick, sickUsed, sickPending, true));
        balances.add(balanceRow("WFH", "Work From Home",
                wfhEligible ? "Weekly (Mon–Sun)" : (hasCustomWfh ? "Disabled (0 / week)" : "Not eligible for Trainee/Intern"),
                wfhAllocated, defaultWfh, hasCustomWfh, wfhUsed, wfhPending, wfhEligible));
        balances.add(balanceRow("OD", "On Duty (OD)", "Counted as Present (no limit)", 0, 0, false, 0, 0, true));

        Map<String, Object> customQuotas = new LinkedHashMap<>();
        customQuotas.put("casualMonthlyQuota", hasCustomCasual ? casualAllocated : null);
        customQuotas.put("sickYearlyQuota", hasCustomSick ? sickAllocated : null);
        customQuotas.put("wfhWeeklyQuota", hasCustomWfh ? wfhAllocated : null);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("leaveYearLabel", leaveYearLabel(refDate));
        res.put("leaveYearStart", yrStart.toString());
        res.put("leaveYearEnd", yrEnd.toString());
        res.put("monthLabel", monthLabel);
        res.put("monthStart", monthStart.toString());
        res.put("monthEnd", monthEnd.toString());
        res.put("weekStart", wkStart.toString());
        res.put("weekEnd", wkEnd.toString());
        res.put("employeeCategory", trainee ? "TRAINEE_INTERN" : "FULL_TIME");
        res.put("wfhEligible", wfhEligible);
        res.put("customQuotas", customQuotas);
        res.put("balances", balances);
        return res;
    }

    private static Map<String, Object> balanceRow(String type, String label, String cycle,
                                                  double allocated, double defaultAllocated, boolean custom,
                                                  double used, double pending, boolean eligible) {
        double available = eligible ? Math.max(0, allocated - used - pending) : 0;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("leaveType", type);
        m.put("label", label);
        m.put("cycle", cycle);
        m.put("allocated", allocated);
        m.put("defaultAllocated", defaultAllocated);
        m.put("custom", custom);
        m.put("used", used);
        m.put("pending", pending);
        m.put("available", available);
        m.put("eligible", eligible);
        return m;
    }

    private static double effectiveDays(LeaveRequest lr, LocalDate winStart, LocalDate winEnd, boolean isHalfDay) {
        double overlap = overlapDays(lr.getStartDate(), lr.getEndDate(), winStart, winEnd);
        if (overlap <= 0) {
            return 0;
        }
        return isHalfDay ? 0.5 : overlap;
    }

    public static double overlapDays(LocalDate aStart, LocalDate aEnd, LocalDate bStart, LocalDate bEnd) {
        LocalDate start = aStart.isAfter(bStart) ? aStart : bStart;
        LocalDate end = aEnd.isBefore(bEnd) ? aEnd : bEnd;
        if (end.isBefore(start)) {
            return 0;
        }
        return java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1;
    }
}
