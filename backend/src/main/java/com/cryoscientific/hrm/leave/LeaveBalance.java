package com.cryoscientific.hrm.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "leave_balances")
@CompoundIndex(name = "uq_leave_balance", def = "{'internalEmployeeId': 1, 'year': 1, 'leaveType': 1}", unique = true)
public class LeaveBalance {

    @Id
    private String id;

    private String internalEmployeeId;
    private int year;
    private LeaveRequest.LeaveType leaveType;
    private double allocatedDays;
    private double usedDays;
    private double pendingDays;
    private Instant updatedAt;
}
