package com.cryoscientific.hrm.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "leave_requests")
@CompoundIndex(name = "idx_leave_emp_status", def = "{'internalEmployeeId': 1, 'status': 1}")
@CompoundIndex(name = "idx_leave_dates", def = "{'startDate': 1, 'endDate': 1}")
public class LeaveRequest {

    public enum LeaveType {
        CASUAL, SICK, WFH, OD, EARNED, UNPAID
    }

    public enum Status {
        PENDING, APPROVED, REJECTED, CANCELLED
    }

    @Id
    private String id;

    private String internalEmployeeId;
    private LeaveType leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private double totalDays;
    private String reason;

    @Builder.Default
    private Status status = Status.PENDING;

    private String reviewedByEmail;
    private Instant reviewedAt;
    private String reviewNote;

    private Instant createdAt;
    private Instant updatedAt;
}
