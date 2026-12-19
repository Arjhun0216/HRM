package com.cryoscientific.hrm.attendance;

import com.cryoscientific.hrm.shift.Shift;

import java.time.*;
import java.util.Comparator;
import java.util.List;

/**
 * Pure, independently unit-testable shift-aware daily attendance calculator.
 * Uses the organization timezone consistently.
 * Never assumes a single punch equals both check-in and check-out (flags MISSING_PUNCH).
 */
public class AttendanceCalculator {

    public record DailyComputation(
            Instant firstCheckIn,
            Instant lastCheckOut,
            long totalWorkMinutes,
            long lateMinutes,
            long earlyDepartureMinutes,
            int punchCount,
            AttendanceDaily.Status status
    ) {}

    public DailyComputation calculate(LocalDate date,
                                      List<Instant> punchTimestamps,
                                      Shift shift,
                                      boolean onApprovedLeave,
                                      ZoneId zoneId) {
        if (onApprovedLeave) {
            return new DailyComputation(null, null, 0, 0, 0, 0, AttendanceDaily.Status.ON_LEAVE);
        }

        if (punchTimestamps == null || punchTimestamps.isEmpty()) {
            boolean isWeekOff = shift != null
                    && shift.getWorkingDays() != null
                    && !shift.getWorkingDays().isEmpty()
                    && !shift.getWorkingDays().contains(date.getDayOfWeek().name());
            return new DailyComputation(null, null, 0, 0, 0, 0,
                    isWeekOff ? AttendanceDaily.Status.WEEK_OFF : AttendanceDaily.Status.ABSENT);
        }

        List<Instant> sorted = punchTimestamps.stream().sorted(Comparator.naturalOrder()).toList();
        Instant first = sorted.getFirst();

        if (sorted.size() == 1) {
            long late = computeLateMinutes(date, first, shift, zoneId);
            return new DailyComputation(first, null, 0, late, 0, 1, AttendanceDaily.Status.MISSING_PUNCH);
        }

        Instant last = sorted.getLast();
        long grossMinutes = Math.max(0, Duration.between(first, last).toMinutes());
        int breakMinutes = (shift != null && grossMinutes > shift.getBreakDurationMinutes() + 180)
                ? shift.getBreakDurationMinutes()
                : 0;
        long netWorkMinutes = Math.max(0, grossMinutes - breakMinutes);

        long lateMinutes = computeLateMinutes(date, first, shift, zoneId);
        long earlyDepartureMinutes = computeEarlyDepartureMinutes(date, last, shift, zoneId);

        AttendanceDaily.Status status = netWorkMinutes < 240
                ? AttendanceDaily.Status.HALF_DAY
                : AttendanceDaily.Status.PRESENT;

        return new DailyComputation(first, last, netWorkMinutes, lateMinutes, earlyDepartureMinutes, sorted.size(), status);
    }

    private long computeLateMinutes(LocalDate date, Instant firstCheckIn, Shift shift, ZoneId zoneId) {
        if (shift == null || shift.getStartTime() == null) {
            return 0;
        }
        LocalTime shiftStart = LocalTime.parse(shift.getStartTime());
        Instant graceDeadline = ZonedDateTime.of(date, shiftStart, zoneId)
                .plusMinutes(shift.getGracePeriodMinutes())
                .toInstant();
        if (firstCheckIn.isAfter(graceDeadline)) {
            return Duration.between(ZonedDateTime.of(date, shiftStart, zoneId).toInstant(), firstCheckIn).toMinutes();
        }
        return 0;
    }

    private long computeEarlyDepartureMinutes(LocalDate date, Instant lastCheckOut, Shift shift, ZoneId zoneId) {
        if (shift == null || shift.getEndTime() == null || shift.getStartTime() == null) {
            return 0;
        }
        LocalTime shiftStart = LocalTime.parse(shift.getStartTime());
        LocalTime shiftEnd = LocalTime.parse(shift.getEndTime());
        LocalDate endDate = shiftEnd.isBefore(shiftStart) ? date.plusDays(1) : date;
        Instant expectedEnd = ZonedDateTime.of(endDate, shiftEnd, zoneId).toInstant();
        if (lastCheckOut.isBefore(expectedEnd)) {
            return Duration.between(lastCheckOut, expectedEnd).toMinutes();
        }
        return 0;
    }
}
