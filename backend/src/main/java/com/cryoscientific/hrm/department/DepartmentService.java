package com.cryoscientific.hrm.department;

import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.auth.UserRepository;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;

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

        String headEmployeeId = normalizeAndValidateHead(request.headEmployeeId());

        Instant now = Instant.now();
        Department department = Department.builder()
                .code(code)
                .name(name)
                .description(request.description())
                .headEmployeeId(headEmployeeId)
                .active(request.active() == null || request.active())
                .createdAt(now)
                .updatedAt(now)
                .build();

        Department saved = departmentRepository.save(department);
        if (headEmployeeId != null) {
            promoteToDepartmentHead(headEmployeeId, saved.getId());
        }
        return enrich(saved);
    }

    public List<DepartmentResponse> findAll() {
        return enrichList(departmentRepository.findAll());
    }

    public List<DepartmentResponse> findForActor(UserPrincipal actor) {
        Optional<Set<String>> scoped = resolveScopedDepartmentIds(actor);
        List<Department> all = departmentRepository.findAll();
        if (scoped.isEmpty()) {
            return enrichList(all);
        }
        Set<String> allowed = scoped.get();
        return enrichList(all.stream().filter(d -> allowed.contains(d.getId())).toList());
    }

    public DepartmentResponse findById(String id) {
        return enrich(getOrThrow(id));
    }

    public DepartmentResponse update(String id, DepartmentRequest request) {
        Department existing = getOrThrow(id);
        String previousHead = existing.getHeadEmployeeId();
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
            String nextHead = normalizeAndValidateHead(request.headEmployeeId());
            existing.setHeadEmployeeId(nextHead);
        }
        if (request.active() != null) {
            existing.setActive(request.active());
        }
        existing.setUpdatedAt(Instant.now());

        Department saved = departmentRepository.save(existing);

        if (saved.getHeadEmployeeId() != null && !saved.getHeadEmployeeId().equals(previousHead)) {
            promoteToDepartmentHead(saved.getHeadEmployeeId(), saved.getId());
        }
        if (previousHead != null && !previousHead.equals(saved.getHeadEmployeeId())) {
            demoteIfNoLongerHead(previousHead);
        }
        return enrich(saved);
    }

    public void delete(String id) {
        Department existing = getOrThrow(id);
        String previousHead = existing.getHeadEmployeeId();
        departmentRepository.delete(existing);
        if (previousHead != null) {
            demoteIfNoLongerHead(previousHead);
        }
    }

    public Department getOrThrow(String id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Department not found: " + id));
    }

    /**
     * Returns Optional.empty() for HR_ADMIN and MANAGER (unrestricted access to all departments & records),
     * or Optional.of(setOfDeptIds) for DEPARTMENT_HEAD (scoped strictly to the departments they lead).
     */
    public Optional<Set<String>> resolveScopedDepartmentIds(UserPrincipal actor) {
        if (actor == null || actor.role() == Role.HR_ADMIN || actor.role() == Role.MANAGER) {
            return Optional.empty();
        }
        if (actor.role() == Role.DEPARTMENT_HEAD) {
            Set<String> deptIds = new LinkedHashSet<>();
            if (actor.employeeId() != null && !actor.employeeId().isBlank()) {
                departmentRepository.findByHeadEmployeeId(actor.employeeId().trim().toUpperCase(Locale.ROOT))
                        .forEach(d -> deptIds.add(d.getId()));
                if (deptIds.isEmpty()) {
                    employeeRepository.findByEmployeeId(actor.employeeId())
                            .map(Employee::getDepartmentId)
                            .filter(id -> id != null && !id.isBlank())
                            .ifPresent(deptIds::add);
                }
            }
            return Optional.of(deptIds);
        }
        return Optional.of(Set.of());
    }

    private String normalizeAndValidateHead(String rawHeadId) {
        if (rawHeadId == null || rawHeadId.isBlank()) {
            return null;
        }
        String headId = rawHeadId.trim().toUpperCase(Locale.ROOT);
        if (!employeeRepository.existsByEmployeeId(headId)) {
            throw ApiException.badRequest("No employee found with Department Lead ID: " + headId);
        }
        return headId;
    }

    private void promoteToDepartmentHead(String employeeId, String departmentId) {
        employeeRepository.findByEmployeeId(employeeId).ifPresent(emp -> {
            if (emp.getDepartmentId() == null || emp.getDepartmentId().isBlank()) {
                emp.setDepartmentId(departmentId);
                emp.setUpdatedAt(Instant.now());
                employeeRepository.save(emp);
            }
        });
        userRepository.findByEmployeeId(employeeId).ifPresent(user -> {
            if (user.getRole() == Role.EMPLOYEE) {
                user.setRole(Role.DEPARTMENT_HEAD);
                userRepository.save(user);
            }
        });
    }

    private void demoteIfNoLongerHead(String employeeId) {
        if (!departmentRepository.existsByHeadEmployeeId(employeeId)) {
            userRepository.findByEmployeeId(employeeId).ifPresent(user -> {
                if (user.getRole() == Role.DEPARTMENT_HEAD) {
                    user.setRole(Role.EMPLOYEE);
                    userRepository.save(user);
                }
            });
        }
    }

    private DepartmentResponse enrich(Department dept) {
        String headName = dept.getHeadEmployeeId() != null
                ? employeeRepository.findByEmployeeId(dept.getHeadEmployeeId()).map(Employee::getFullName).orElse(null)
                : null;
        long count = employeeRepository.findByDepartmentId(dept.getId()).size();
        return DepartmentResponse.from(dept, headName, count);
    }

    private List<DepartmentResponse> enrichList(List<Department> depts) {
        List<Employee> allEmployees = employeeRepository.findAll();
        Map<String, String> namesByEmpId = allEmployees.stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Employee::getFullName, (a, b) -> a));
        Map<String, Long> countsByDeptId = allEmployees.stream()
                .filter(e -> e.getDepartmentId() != null && !e.getDepartmentId().isBlank())
                .collect(Collectors.groupingBy(Employee::getDepartmentId, Collectors.counting()));
        return depts.stream()
                .map(d -> DepartmentResponse.from(
                        d,
                        d.getHeadEmployeeId() != null ? namesByEmpId.get(d.getHeadEmployeeId()) : null,
                        countsByDeptId.getOrDefault(d.getId(), 0L)
                ))
                .toList();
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
