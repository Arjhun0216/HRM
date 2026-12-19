package com.cryoscientific.hrm.shift;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ShiftRepository extends MongoRepository<Shift, String> {
    Optional<Shift> findByCode(String code);
    boolean existsByCode(String code);
    boolean existsByNameIgnoreCase(String name);
}
