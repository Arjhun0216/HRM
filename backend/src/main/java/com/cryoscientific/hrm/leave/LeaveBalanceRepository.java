package com.cryoscientific.hrm.leave;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface LeaveBalanceRepository extends MongoRepository<LeaveBalance, String> {
    List<LeaveBalance> findByInternalEmployeeIdAndYear(String internalEmployeeId, int year);
    Optional<LeaveBalance> findByInternalEmployeeIdAndYearAndLeaveType(
            String internalEmployeeId, int year, LeaveRequest.LeaveType leaveType);
}
