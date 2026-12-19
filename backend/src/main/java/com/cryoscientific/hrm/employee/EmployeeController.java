package com.cryoscientific.hrm.employee;

import com.cryoscientific.hrm.auth.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    @PostMapping
    public ResponseEntity<EmployeeResponse> create(@Valid @RequestBody EmployeeRequest request,
                                                   @AuthenticationPrincipal UserPrincipal actor) {
        return ResponseEntity.status(HttpStatus.CREATED).body(employeeService.create(request, actor));
    }

    @GetMapping
    public List<EmployeeResponse> list(@RequestParam(required = false) String departmentId) {
        return employeeService.findAll(departmentId);
    }

    @GetMapping("/{id}")
    public EmployeeResponse get(@PathVariable String id) {
        return employeeService.findById(id);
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
    public ResponseEntity<Void> delete(@PathVariable String id) {
        employeeService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
