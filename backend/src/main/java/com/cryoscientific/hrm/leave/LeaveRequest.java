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

    public enum DurationType {
        FULL_DAY, HALF_DAY
    }

    public enum Status {
        PENDING,          // Step 1: awaiting Team Leader approval
        PENDING_MANAGER,  // Step 2: Team Leader approved (or Team Lead applied) -> awaiting Manager / HR Admin final approval
        APPROVED,         // Final approved
        REJECTED,
        CANCELLED
    }

    @Id
    private String id;

    private String internalEmployeeId;
    private LeaveType leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private double totalDays;

    @Builder.Default
    private DurationType durationType = DurationType.FULL_DAY;
    private String halfDayStartTime; // e.g., "09:30" (used when durationType == HALF_DAY)
    private String halfDayEndTime;   // e.g., "13:30" (used when durationType == HALF_DAY)

    private String reason;

    @Builder.Default
    private Status status = Status.PENDING;

    // Two-step approval trail
    private String teamLeadApprovedByEmail;
    private Instant teamLeadApprovedAt;
    private String teamLeadNote;

    private String managerApprovedByEmail;
    private Instant managerApprovedAt;
    private String managerNote;

    // Final review metadata (kept for backwards compatibility)
    private String reviewedByEmail;
    private Instant reviewedAt;
    private String reviewNote;

    private Instant createdAt;
    private Instant updatedAt;
}
