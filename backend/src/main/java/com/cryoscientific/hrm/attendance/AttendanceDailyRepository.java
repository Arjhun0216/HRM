package com.cryoscientific.hrm.attendance;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceDailyRepository extends MongoRepository<AttendanceDaily, String> {
    Optional<AttendanceDaily> findByInternalEmployeeIdAndDate(String internalEmployeeId, LocalDate date);
    List<AttendanceDaily> findByDate(LocalDate date);

    // Explicit $gte/$lte because Spring Data MongoDB's derived "Between" is exclusive ($gt/$lt) and drops start/end dates!
    @Query("{ 'date': { '$gte': ?0, '$lte': ?1 } }")
    List<AttendanceDaily> findByDateBetween(LocalDate start, LocalDate end);

    @Query(value = "{ 'internalEmployeeId': ?0, 'date': { '$gte': ?1, '$lte': ?2 } }", sort = "{ 'date': -1 }")
    List<AttendanceDaily> findByInternalEmployeeIdAndDateBetweenOrderByDateDesc(
            String internalEmployeeId, LocalDate start, LocalDate end);
}
