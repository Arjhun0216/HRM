package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.auth.Role;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeviceTokenRepository extends MongoRepository<DeviceToken, String> {
    Optional<DeviceToken> findByToken(String token);
    void deleteByToken(String token);
    void deleteByUserId(String userId);
    List<DeviceToken> findByRole(Role role);
    List<DeviceToken> findByRoleAndDepartmentId(Role role, String departmentId);
    List<DeviceToken> findByEmployeeId(String employeeId);
    List<DeviceToken> findByEmployeeIdIn(Collection<String> employeeIds);
}
