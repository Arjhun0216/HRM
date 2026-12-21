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
