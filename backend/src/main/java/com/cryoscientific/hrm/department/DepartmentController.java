package com.cryoscientific.hrm.department;

import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * HTTP layer: receives REST requests, validates DTOs, delegates to Service.
 * HR_ADMIN (Manager) sees all departments; DEPARTMENT_HEAD sees only their own department(s).
 */
@RestController
@RequestMapping("/api/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    @PostMapping
    public ResponseEntity<DepartmentResponse> create(@Valid @RequestBody DepartmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(departmentService.create(request));
    }

    @GetMapping
    public List<DepartmentResponse> list(@AuthenticationPrincipal UserPrincipal actor) {
        return departmentService.findForActor(actor);
    }

    @GetMapping("/{id}")
    public DepartmentResponse get(@PathVariable String id, @AuthenticationPrincipal UserPrincipal actor) {
        Optional<Set<String>> scoped = departmentService.resolveScopedDepartmentIds(actor);
        if (scoped.isPresent() && !scoped.get().contains(id)) {
            throw ApiException.forbidden("You can only view your assigned department.");
        }
        return departmentService.findById(id);
    }

    @PutMapping("/{id}")
    public DepartmentResponse update(@PathVariable String id,
                                     @Valid @RequestBody DepartmentRequest request) {
        return departmentService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        departmentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
