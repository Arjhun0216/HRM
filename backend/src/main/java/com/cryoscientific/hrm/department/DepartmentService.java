package com.cryoscientific.hrm.department;

import com.cryoscientific.hrm.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Business logic layer: sits between Controller (HTTP) and Repository (MongoDB).
 */
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentResponse create(DepartmentRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();

        if (departmentRepository.existsByCode(code)) {
            throw ApiException.conflict("Department code already exists: " + code);
        }
        if (departmentRepository.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("Department name already exists: " + name);
        }

        Instant now = Instant.now();
        Department department = Department.builder()
                .code(code)
                .name(name)
                .description(request.description())
                .headEmployeeId(request.headEmployeeId())
                .active(request.active() == null || request.active())
                .createdAt(now)
                .updatedAt(now)
                .build();

        return DepartmentResponse.from(departmentRepository.save(department));
    }

    public List<DepartmentResponse> findAll() {
        return departmentRepository.findAll().stream()
                .map(DepartmentResponse::from)
                .toList();
    }

    public DepartmentResponse findById(String id) {
        return DepartmentResponse.from(getOrThrow(id));
    }

    public DepartmentResponse update(String id, DepartmentRequest request) {
        Department existing = getOrThrow(id);
        String nextCode = request.code().trim().toUpperCase(Locale.ROOT);
        String nextName = request.name().trim();

        if (!existing.getCode().equals(nextCode) && departmentRepository.existsByCode(nextCode)) {
            throw ApiException.conflict("Department code already exists: " + nextCode);
        }
        if (!existing.getName().equalsIgnoreCase(nextName) && departmentRepository.existsByNameIgnoreCase(nextName)) {
            throw ApiException.conflict("Department name already exists: " + nextName);
        }

        existing.setCode(nextCode);
        existing.setName(nextName);
        existing.setDescription(request.description());
        existing.setHeadEmployeeId(request.headEmployeeId());
        if (request.active() != null) {
            existing.setActive(request.active());
        }
        existing.setUpdatedAt(Instant.now());

        return DepartmentResponse.from(departmentRepository.save(existing));
    }

    public void delete(String id) {
        Department existing = getOrThrow(id);
        departmentRepository.delete(existing);
    }

    public Department getOrThrow(String id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Department not found: " + id));
    }
}
