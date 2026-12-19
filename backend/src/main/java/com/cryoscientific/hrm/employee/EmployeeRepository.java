package com.cryoscientific.hrm.employee;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends MongoRepository<Employee, String> {

    Optional<Employee> findByEmployeeId(String employeeId);

    List<Employee> findByDepartmentId(String departmentId);

    boolean existsByEmployeeId(String employeeId);

    boolean existsByEmailIgnoreCase(String email);
}
