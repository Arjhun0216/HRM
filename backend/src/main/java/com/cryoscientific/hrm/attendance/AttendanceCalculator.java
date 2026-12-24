package com.cryoscientific.hrm.attendance;

import com.cryoscientific.hrm.shift.Shift;

import java.time.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure, independently unit-testable shift-aware daily attendance calculator.
 * Uses the organization timezone consistently.
 *
 * Daily window rule:
 *  - First punch at or after 06:00 AM is the day's Login time (firstCheckIn).
 *  - Last punch at or before 11:59:59 PM is the day's Logout time (lastCheckOut).
 *  - Intermediate punches between first login and last logout are paired as Break Intervals.
 *  - Single punch within the window flags MISSING_PUNCH.
 */
public class AttendanceCalculator {

    public static final LocalTime DAY_WINDOW_START = LocalTime.of(6, 0, 0);
    public static final LocalTime DAY_WINDOW_END = LocalTime.of(23, 59, 59);
    public static final LocalTime DEFAULT_SHIFT_START = LocalTime.of(9, 30, 0);
    public static final LocalTime DEFAULT_SHIFT_END = LocalTime.of(18, 0, 0);
    public static final LocalTime HALF_DAY_LATE_CUTOFF = LocalTime.of(9, 31, 0);

    public record DailyComputation(
            Instant firstCheckIn,
            Instant lastCheckOut,
            List<AttendanceDaily.BreakInterval> breaks,
            long totalBreakMinutes,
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
        return calculate(date, punchTimestamps, shift, onApprovedLeave, zoneId, false);
    }

    public DailyComputation calculate(LocalDate date,
                                      List<Instant> punchTimestamps,
                                      Shift shift,
                                      boolean onApprovedLeave,
                                      ZoneId zoneId,
                                      boolean dayInProgress) {
        if (onApprovedLeave) {
            return new DailyComputation(null, null, List.of(), 0, 0, 0, 0, 0, AttendanceDaily.Status.ON_LEAVE);
        }

        Instant windowStart = ZonedDateTime.of(date, DAY_WINDOW_START, zoneId).toInstant();
        Instant windowEnd = ZonedDateTime.of(date, DAY_WINDOW_END, zoneId).toInstant();

        List<Instant> sorted = punchTimestamps == null ? List.of() : punchTimestamps.stream()
                .filter(p -> !p.isBefore(windowStart) && !p.isAfter(windowEnd))
                .sorted(Comparator.naturalOrder())
                .toList();

        if (sorted.isEmpty()) {
            boolean isWeekOff = shift != null
                    && shift.getWorkingDays() != null
                    && !shift.getWorkingDays().isEmpty()
                    && !shift.getWorkingDays().contains(date.getDayOfWeek().name());
            return new DailyComputation(null, null, List.of(), 0, 0, 0, 0, 0,
                    isWeekOff ? AttendanceDaily.Status.WEEK_OFF : AttendanceDaily.Status.ABSENT);
        }

        Instant first = sorted.getFirst();
        long lateMinutes = computeLateMinutes(date, first, shift, zoneId);
        boolean lateHalfDay = isLateForHalfDay(date, first, shift, zoneId);
        // Status (PRESENT / HALF_DAY) is determined strictly by the first attendance punch.
        AttendanceDaily.Status firstPunchStatus = lateHalfDay
                ? AttendanceDaily.Status.HALF_DAY
                : AttendanceDaily.Status.PRESENT;

        if (sorted.size() == 1) {
            // While the workday is still in progress (today), first punch marks PRESENT (or HALF_DAY if after 9:31 AM).
            // Only flag MISSING_PUNCH after the day has ended without a logout punch.
            AttendanceDaily.Status singlePunchStatus = dayInProgress
                    ? firstPunchStatus
                    : (lateHalfDay ? AttendanceDaily.Status.HALF_DAY : AttendanceDaily.Status.MISSING_PUNCH);
            return new DailyComputation(first, null, List.of(), 0, 0, lateMinutes, 0, 1, singlePunchStatus);
        }

        // While the workday is still in progress, punches alternate strictly as IN / OUT:
        //  - Odd punch count  (3, 5, ...): returned from break -> ACTIVE (lastCheckOut = null), live work hours tick.
        //  - Even punch count (2, 4, ...): stepped out / logged out -> break is OPEN, work hours pause at lastCheckOut.
        if (dayInProgress) {
            List<AttendanceDaily.BreakInterval> breaks = new ArrayList<>();
            long detectedBreakMinutes = 0;

            if (sorted.size() % 2 == 1) {
                for (int i = 1; i + 1 < sorted.size(); i += 2) {
                    Instant breakStart = sorted.get(i);
                    Instant breakEnd = sorted.get(i + 1);
                    long dur = Math.max(0, Duration.between(breakStart, breakEnd).toMinutes());
                    breaks.add(AttendanceDaily.BreakInterval.builder()
                            .start(breakStart)
                            .end(breakEnd)
                            .durationMinutes(dur)
                            .build());
                    detectedBreakMinutes += dur;
                }
                return new DailyComputation(
                        first,
                        null,
                        breaks,
                        detectedBreakMinutes,
                        0, // left 0 so live net hours (now - first - completedBreaks) tick while active
                        lateMinutes,
                        0,
                        sorted.size(),
                        firstPunchStatus
                );
            } else {
                // Closed intermediate breaks (pairs between first login and current logout)
                for (int i = 1; i + 1 < sorted.size() - 1; i += 2) {
                    Instant breakStart = sorted.get(i);
                    Instant breakEnd = sorted.get(i + 1);
                    long dur = Math.max(0, Duration.between(breakStart, breakEnd).toMinutes());
                    breaks.add(AttendanceDaily.BreakInterval.builder()
                            .start(breakStart)
                            .end(breakEnd)
                            .durationMinutes(dur)
                            .build());
                    detectedBreakMinutes += dur;
                }
                Instant last = sorted.getLast();
                // Open break starting at the latest logout punch until the employee logs back in (or day ends)
                breaks.add(AttendanceDaily.BreakInterval.builder()
                        .start(last)
                        .end(null)
                        .durationMinutes(0)
                        .build());
                long grossMinutes = Math.max(0, Duration.between(first, last).toMinutes());
                long netWorkMinutes = Math.max(0, grossMinutes - detectedBreakMinutes);
                return new DailyComputation(
                        first,
                        last,
                        breaks,
                        detectedBreakMinutes,
                        netWorkMinutes,
                        lateMinutes,
                        0,
                        sorted.size(),
                        firstPunchStatus
                );
            }
        }

        Instant last = sorted.getLast();
        long grossMinutes = Math.max(0, Duration.between(first, last).toMinutes());

        // Intermediate punches (indices 1 .. n-2) represent stepping out and coming back (break intervals)
        List<AttendanceDaily.BreakInterval> breaks = new ArrayList<>();
        long detectedBreakMinutes = 0;
        if (sorted.size() > 2) {
            for (int i = 1; i < sorted.size() - 1; i += 2) {
                Instant breakStart = sorted.get(i);
                Instant breakEnd = (i + 1 < sorted.size() - 1) ? sorted.get(i + 1) : null;
                long dur = (breakEnd != null) ? Math.max(0, Duration.between(breakStart, breakEnd).toMinutes()) : 0;
                breaks.add(AttendanceDaily.BreakInterval.builder()
                        .start(breakStart)
                        .end(breakEnd)
                        .durationMinutes(dur)
                        .build());
                detectedBreakMinutes += dur;
            }
        }

        long breakMinutes = !breaks.isEmpty()
                ? detectedBreakMinutes
                : (shift != null && grossMinutes > shift.getBreakDurationMinutes() + 180)
                        ? shift.getBreakDurationMinutes()
                        : 0;
        long netWorkMinutes = Math.max(0, grossMinutes - breakMinutes);

        long earlyDepartureMinutes = computeEarlyDepartureMinutes(date, last, shift, zoneId);

        return new DailyComputation(
                first,
                last,
                breaks,
                breakMinutes,
                netWorkMinutes,
                lateMinutes,
                earlyDepartureMinutes,
                sorted.size(),
                firstPunchStatus
        );
    }

    private boolean isLateForHalfDay(LocalDate date, Instant firstCheckIn, Shift shift, ZoneId zoneId) {
        // Apply strict 9:31 AM -> HALF_DAY rule for the organization's default 9:30 AM schedule (no custom shift or 09:30 shift)
        if (shift != null && shift.getStartTime() != null && !"09:30".equals(shift.getStartTime().trim())) {
            return false;
        }
        Instant cutoff = ZonedDateTime.of(date, HALF_DAY_LATE_CUTOFF, zoneId).toInstant();
        return firstCheckIn.isAfter(cutoff);
    }

    private long computeLateMinutes(LocalDate date, Instant firstCheckIn, Shift shift, ZoneId zoneId) {
        LocalTime shiftStart = (shift != null && shift.getStartTime() != null)
                ? LocalTime.parse(shift.getStartTime())
                : DEFAULT_SHIFT_START;
        int grace = (shift != null) ? shift.getGracePeriodMinutes() : 0;
        Instant expectedStart = ZonedDateTime.of(date, shiftStart, zoneId).toInstant();
        Instant graceDeadline = ZonedDateTime.of(date, shiftStart, zoneId).plusMinutes(grace).toInstant();
        if (firstCheckIn.isAfter(graceDeadline)) {
            return Duration.between(expectedStart, firstCheckIn).toMinutes();
        }
        return 0;
    }

    private long computeEarlyDepartureMinutes(LocalDate date, Instant lastCheckOut, Shift shift, ZoneId zoneId) {
        LocalTime shiftStart = (shift != null && shift.getStartTime() != null)
                ? LocalTime.parse(shift.getStartTime())
                : DEFAULT_SHIFT_START;
        LocalTime shiftEnd = (shift != null && shift.getEndTime() != null)
                ? LocalTime.parse(shift.getEndTime())
                : DEFAULT_SHIFT_END;
        LocalDate endDate = shiftEnd.isBefore(shiftStart) ? date.plusDays(1) : date;
        Instant expectedEnd = ZonedDateTime.of(endDate, shiftEnd, zoneId).toInstant();
        if (lastCheckOut.isBefore(expectedEnd)) {
            return Duration.between(lastCheckOut, expectedEnd).toMinutes();
        }
        return 0;
    }
}
