package com.cryoscientific.hrm.biometric;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceUserRepository extends MongoRepository<DeviceUser, String> {

    Optional<DeviceUser> findByDeviceSerialNumberAndDeviceUserId(String deviceSerialNumber, String deviceUserId);

    List<DeviceUser> findByLinkStatus(DeviceUser.LinkStatus status);

    List<DeviceUser> findByInternalEmployeeId(String internalEmployeeId);
}
