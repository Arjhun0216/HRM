package com.cryoscientific.hrm.biometric;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface MachineLogRepository extends MongoRepository<MachineLog, String> {

    List<MachineLog> findTop200ByOrderByCreatedAtDesc();

    List<MachineLog> findTop200ByEventTypeOrderByCreatedAtDesc(String eventType);

    List<MachineLog> findTop200BySerialNumberOrderByCreatedAtDesc(String serialNumber);

    List<MachineLog> findTop200BySerialNumberAndEventTypeOrderByCreatedAtDesc(String serialNumber, String eventType);
}
