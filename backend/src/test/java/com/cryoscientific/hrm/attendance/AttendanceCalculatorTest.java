package com.cryoscientific.hrm.attendance;

import com.cryoscientific.hrm.shift.Shift;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AttendanceCalculatorTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final AttendanceCalculator calculator = new AttendanceCalculator();

    private Shift generalShift() {
        return Shift.builder()
                .id("s1")
                .code("GEN")
                .name("General Shift")
                .startTime("09:00")
                .endTime("18:00")
                .gracePeriodMinutes(15)
                .breakDurationMinutes(60)
                .workingDays(List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"))
                .active(true)
                .build();
    }

    private Instant atIst(LocalDate date, int hour, int minute) {
        return ZonedDateTime.of(date.getYear(), date.getMonthValue(), date.getDayOfMonth(), hour, minute, 0, 0, IST).toInstant();
    }

    @Test
    void calculatesNormalFullDayWithBreakDeduction() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(atIst(monday, 9, 5), atIst(monday, 18, 10)), generalShift(), false, IST);

        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(res.lateMinutes()).isZero();
        assertThat(res.earlyDepartureMinutes()).isZero();
        assertThat(res.totalWorkMinutes()).isEqualTo(485); // 545 gross - 60 break
        assertThat(res.punchCount()).isEqualTo(2);
    }

    @Test
    void detectsLateArrivalAndEarlyDeparture() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(atIst(monday, 9, 30), atIst(monday, 17, 15)), generalShift(), false, IST);

        assertThat(res.lateMinutes()).isEqualTo(30);
        assertThat(res.earlyDepartureMinutes()).isEqualTo(45);
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
    }

    @Test
    void handlesMultiplePunchesUsingFirstAndLast() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(
                atIst(monday, 13, 0),
                atIst(monday, 9, 0),
                atIst(monday, 18, 0),
                atIst(monday, 14, 0)
        ), generalShift(), false, IST);

        assertThat(res.firstCheckIn()).isEqualTo(atIst(monday, 9, 0));
        assertThat(res.lastCheckOut()).isEqualTo(atIst(monday, 18, 0));
        assertThat(res.breaks()).hasSize(1);
        assertThat(res.breaks().getFirst().getDurationMinutes()).isEqualTo(60);
        assertThat(res.totalBreakMinutes()).isEqualTo(60);
        assertThat(res.totalWorkMinutes()).isEqualTo(480);
        assertThat(res.punchCount()).isEqualTo(4);
    }

    @Test
    void ignoresPunchesBefore6AmAndPairsMultipleBreaks() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(
                atIst(monday, 5, 30),  // ignored (before 6:00 AM)
                atIst(monday, 8, 45),  // first login
                atIst(monday, 11, 0),  // break 1 start
                atIst(monday, 11, 15), // break 1 end (15m)
                atIst(monday, 13, 0),  // break 2 start
                atIst(monday, 13, 45), // break 2 end (45m)
                atIst(monday, 19, 30)  // last logout before 11:59 PM
        ), generalShift(), false, IST);

        assertThat(res.firstCheckIn()).isEqualTo(atIst(monday, 8, 45));
        assertThat(res.lastCheckOut()).isEqualTo(atIst(monday, 19, 30));
        assertThat(res.breaks()).hasSize(2);
        assertThat(res.totalBreakMinutes()).isEqualTo(60);
        assertThat(res.totalWorkMinutes()).isEqualTo(585); // 645 gross - 60 break
        assertThat(res.punchCount()).isEqualTo(6);
    }

    @Test
    void flagsSinglePunchAsMissingPunch() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(atIst(monday, 9, 2)), generalShift(), false, IST);

        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.MISSING_PUNCH);
        assertThat(res.firstCheckIn()).isEqualTo(atIst(monday, 9, 2));
        assertThat(res.lastCheckOut()).isNull();
        assertThat(res.totalWorkMinutes()).isZero();
    }

    @Test
    void marksSinglePunchAsPresentWhileWorkdayIsInProgress() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(atIst(monday, 9, 2)), generalShift(), false, IST, true);

        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(res.firstCheckIn()).isEqualTo(atIst(monday, 9, 2));
        assertThat(res.lastCheckOut()).isNull();
        assertThat(res.punchCount()).isEqualTo(1);
    }

    @Test
    void calculatesLateFromDefault930AmAndEarlyFrom6PmWhenNoShiftAssigned() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(atIst(monday, 9, 50), atIst(monday, 17, 30)), null, false, IST);

        assertThat(res.lateMinutes()).isEqualTo(20);
        assertThat(res.earlyDepartureMinutes()).isEqualTo(30);
        assertThat(res.totalWorkMinutes()).isEqualTo(460);
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.HALF_DAY);
    }

    @Test
    void marksLoginAfter931AmAsHalfDayEvenOnSinglePunch() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var onTime = calculator.calculate(monday, List.of(atIst(monday, 9, 31)), null, false, IST, true);
        var late = calculator.calculate(monday, List.of(atIst(monday, 9, 32)), null, false, IST, true);

        assertThat(onTime.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(late.status()).isEqualTo(AttendanceDaily.Status.HALF_DAY);
        assertThat(late.lateMinutes()).isEqualTo(2);
    }

    @Test
    void handlesTwoPunchesDuringDayAsPresentWithOpenBreakAndPausedWork() {
        LocalDate thursday = LocalDate.of(2026, 12, 24);
        var res = calculator.calculate(thursday, List.of(
                atIst(thursday, 9, 15), // first login (on time -> PRESENT)
                atIst(thursday, 9, 30)  // logged out -> break opens
        ), null, false, IST, true);

        assertThat(res.firstCheckIn()).isEqualTo(atIst(thursday, 9, 15));
        assertThat(res.lastCheckOut()).isEqualTo(atIst(thursday, 9, 30));
        assertThat(res.breaks()).hasSize(1);
        assertThat(res.breaks().getFirst().getStart()).isEqualTo(atIst(thursday, 9, 30));
        assertThat(res.breaks().getFirst().getEnd()).isNull();
        assertThat(res.totalBreakMinutes()).isZero();
        assertThat(res.totalWorkMinutes()).isEqualTo(15);
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(res.punchCount()).isEqualTo(2);
    }

    @Test
    void handlesFourPunchesDuringDayWithOneClosedBreakAndOneOpenBreak() {
        LocalDate thursday = LocalDate.of(2026, 12, 24);
        var res = calculator.calculate(thursday, List.of(
                atIst(thursday, 9, 15),  // first login (on time -> PRESENT)
                atIst(thursday, 9, 30),  // break 1 start
                atIst(thursday, 9, 53),  // break 1 end (23m)
                atIst(thursday, 13, 0)   // logged out -> break 2 opens
        ), null, false, IST, true);

        assertThat(res.firstCheckIn()).isEqualTo(atIst(thursday, 9, 15));
        assertThat(res.lastCheckOut()).isEqualTo(atIst(thursday, 13, 0));
        assertThat(res.breaks()).hasSize(2);
        assertThat(res.breaks().get(0).getEnd()).isEqualTo(atIst(thursday, 9, 53));
        assertThat(res.breaks().get(0).getDurationMinutes()).isEqualTo(23);
        assertThat(res.breaks().get(1).getStart()).isEqualTo(atIst(thursday, 13, 0));
        assertThat(res.breaks().get(1).getEnd()).isNull();
        assertThat(res.totalBreakMinutes()).isEqualTo(23);
        assertThat(res.totalWorkMinutes()).isEqualTo(202); // 225 gross - 23 break
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(res.punchCount()).isEqualTo(4);
    }

    @Test
    void handlesThreePunchesAsOneCompletedBreakAndStillLoggedInPresent() {
        LocalDate thursday = LocalDate.of(2026, 12, 24);
        var res = calculator.calculate(thursday, List.of(
                atIst(thursday, 9, 15), // first login (on time)
                atIst(thursday, 9, 30), // break start
                atIst(thursday, 9, 53)  // break end (still logged in!)
        ), null, false, IST, true);

        assertThat(res.firstCheckIn()).isEqualTo(atIst(thursday, 9, 15));
        assertThat(res.lastCheckOut()).isNull();
        assertThat(res.breaks()).hasSize(1);
        assertThat(res.breaks().getFirst().getStart()).isEqualTo(atIst(thursday, 9, 30));
        assertThat(res.breaks().getFirst().getEnd()).isEqualTo(atIst(thursday, 9, 53));
        assertThat(res.totalBreakMinutes()).isEqualTo(23);
        assertThat(res.totalWorkMinutes()).isZero(); // live hours tick while active
        assertThat(res.lateMinutes()).isZero();
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(res.punchCount()).isEqualTo(3);
    }

    @Test
    void statusDependsStrictlyOnFirstAttendanceEvenIfShortDay() {
        LocalDate thursday = LocalDate.of(2026, 12, 24);
        var onTimeShort = calculator.calculate(thursday, List.of(
                atIst(thursday, 9, 15),
                atIst(thursday, 11, 0)
        ), null, false, IST, false);
        var lateLong = calculator.calculate(thursday, List.of(
                atIst(thursday, 9, 32),
                atIst(thursday, 19, 0)
        ), null, false, IST, false);

        assertThat(onTimeShort.status()).isEqualTo(AttendanceDaily.Status.PRESENT);
        assertThat(lateLong.status()).isEqualTo(AttendanceDaily.Status.HALF_DAY);
    }

    @Test
    void returnsOnLeaveWhenApprovedLeaveExists() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        var res = calculator.calculate(monday, List.of(), generalShift(), true, IST);
        assertThat(res.status()).isEqualTo(AttendanceDaily.Status.ON_LEAVE);
    }

    @Test
    void distinguishesWeekOffFromAbsent() {
        LocalDate sunday = LocalDate.of(2026, 12, 13);
        LocalDate monday = LocalDate.of(2026, 12, 14);

        assertThat(calculator.calculate(sunday, List.of(), generalShift(), false, IST).status())
                .isEqualTo(AttendanceDaily.Status.WEEK_OFF);
        assertThat(calculator.calculate(monday, List.of(), generalShift(), false, IST).status())
                .isEqualTo(AttendanceDaily.Status.ABSENT);
    }
}
