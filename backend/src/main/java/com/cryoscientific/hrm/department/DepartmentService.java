package com.cryoscientific.hrm.department;

import com.cryoscientific.hrm.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentResponse create(DepartmentRequest request) {
        String name = request.name().trim();
        if (departmentRepository.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("Department already exists: " + name);
        }

        String code = (request.code() != null && !request.code().isBlank())
                ? request.code().trim().toUpperCase(Locale.ROOT)
                : generateUniqueCode(name);

        if (departmentRepository.existsByCode(code)) {
            throw ApiException.conflict("Department code already exists: " + code);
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
        String nextName = request.name().trim();
        String nextCode = (request.code() != null && !request.code().isBlank())
                ? request.code().trim().toUpperCase(Locale.ROOT)
                : existing.getCode();

        if (!existing.getCode().equals(nextCode) && departmentRepository.existsByCode(nextCode)) {
            throw ApiException.conflict("Department code already exists: " + nextCode);
        }
        if (!existing.getName().equalsIgnoreCase(nextName) && departmentRepository.existsByNameIgnoreCase(nextName)) {
            throw ApiException.conflict("Department already exists: " + nextName);
        }

        existing.setCode(nextCode);
        existing.setName(nextName);
        if (request.description() != null) {
            existing.setDescription(request.description());
        }
        if (request.headEmployeeId() != null) {
            existing.setHeadEmployeeId(request.headEmployeeId());
        }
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

    private String generateUniqueCode(String name) {
        String cleaned = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "DEPT";
        }
        String base = cleaned.length() > 14 ? cleaned.substring(0, 14) : cleaned;
        String candidate = base;
        int counter = 2;
        while (departmentRepository.existsByCode(candidate)) {
            String suffix = "_" + counter++;
            candidate = (base.length() + suffix.length() > 20 ? base.substring(0, 20 - suffix.length()) : base) + suffix;
        }
        return candidate;
    }
}
