package com.cryoscientific.hrm.employee;

import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.department.DepartmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/api/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;
    private final DepartmentService departmentService;

    @PostMapping
    public ResponseEntity<EmployeeResponse> create(@Valid @RequestBody EmployeeRequest request,
                                                   @AuthenticationPrincipal UserPrincipal actor) {
        return ResponseEntity.status(HttpStatus.CREATED).body(employeeService.create(request, actor));
    }

    @GetMapping
    public List<EmployeeResponse> list(@RequestParam(required = false) String departmentId,
                                       @AuthenticationPrincipal UserPrincipal actor) {
        return employeeService.findAllForActor(departmentId, actor);
    }

    @GetMapping("/{id}")
    public EmployeeResponse get(@PathVariable String id, @AuthenticationPrincipal UserPrincipal actor) {
        EmployeeResponse emp = employeeService.findById(id);
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isPresent() && (emp.departmentId() == null || !scoped.get().contains(emp.departmentId()))) {
            throw ApiException.forbidden("You can only view employees in your department.");
        }
        return emp;
    }

    @PutMapping("/{id}")
    public EmployeeResponse update(@PathVariable String id,
                                   @Valid @RequestBody EmployeeRequest request) {
        return employeeService.update(id, request);
    }

    public record AssignDepartmentRequest(String departmentId) {}

    @PatchMapping("/{id}/department")
    public EmployeeResponse assignDepartment(@PathVariable String id,
                                             @RequestBody AssignDepartmentRequest request,
                                             @AuthenticationPrincipal UserPrincipal actor) {
        return employeeService.assignDepartment(id, request.departmentId(), actor);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id,
                                       @AuthenticationPrincipal UserPrincipal actor) {
        employeeService.delete(id, actor);
        return ResponseEntity.noContent().build();
    }
}
