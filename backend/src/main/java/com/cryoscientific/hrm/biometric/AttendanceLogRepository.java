package com.cryoscientific.hrm.biometric;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;

public interface AttendanceLogRepository extends MongoRepository<AttendanceLog, String> {

    boolean existsByDedupKey(String dedupKey);

    List<AttendanceLog> findTop100ByOrderByServerReceivedAtDesc();

    List<AttendanceLog> findTop20ByOrderByServerReceivedAtDesc();

    List<AttendanceLog> findByDeviceSerialNumberAndDeviceUserId(String deviceSerialNumber, String deviceUserId);

    List<AttendanceLog> findByInternalEmployeeId(String internalEmployeeId);

    List<AttendanceLog> findByServerReceivedAtBetween(Instant start, Instant end);
}
