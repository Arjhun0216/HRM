package com.cryoscientific.hrm.department;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data MongoDB generates the database queries automatically from method names!
 */
public interface DepartmentRepository extends MongoRepository<Department, String> {

    Optional<Department> findByCode(String code);

    List<Department> findByHeadEmployeeId(String headEmployeeId);

    boolean existsByHeadEmployeeId(String headEmployeeId);

    boolean existsByCode(String code);

    boolean existsByNameIgnoreCase(String name);
}
