package com.cryoscientific.hrm.attendance;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceDailyRepository extends MongoRepository<AttendanceDaily, String> {
    Optional<AttendanceDaily> findByInternalEmployeeIdAndDate(String internalEmployeeId, LocalDate date);
    List<AttendanceDaily> findByDate(LocalDate date);
    List<AttendanceDaily> findByDateBetween(LocalDate start, LocalDate end);
    List<AttendanceDaily> findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(
            String internalEmployeeId, LocalDate start, LocalDate end);
}
