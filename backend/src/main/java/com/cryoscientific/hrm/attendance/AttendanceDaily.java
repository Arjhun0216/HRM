package com.cryoscientific.hrm.attendance;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "attendance_daily")
@CompoundIndex(name = "uq_daily_emp_date", def = "{'internalEmployeeId': 1, 'date': 1}", unique = true)
@CompoundIndex(name = "idx_daily_date_status", def = "{'date': 1, 'status': 1}")
public class AttendanceDaily {

    public enum Status {
        PRESENT,
        ABSENT,
        HALF_DAY,
        ON_LEAVE,
        WEEK_OFF,
        MISSING_PUNCH
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BreakInterval {
        private Instant start;
        private Instant end;
        private long durationMinutes;
    }

    @Id
    private String id;

    private String internalEmployeeId;
    private LocalDate date;
    private String shiftId;

    private Instant firstCheckIn;
    private Instant lastCheckOut;

    private List<BreakInterval> breaks;
    private long totalBreakMinutes;

    private long totalWorkMinutes;
    private long lateMinutes;
    private long earlyDepartureMinutes;
    private int punchCount;

    private Status status;

    private List<String> sourceLogIds;

    @Builder.Default
    private boolean manualOverride = false;
    private String overrideNote;
    private String overrideByEmail;

    private Instant calculatedAt;
    private Instant updatedAt;
}
