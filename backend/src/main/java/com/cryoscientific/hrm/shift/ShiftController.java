package com.cryoscientific.hrm.shift;

import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/shifts")
@RequiredArgsConstructor
public class ShiftController {

    private final ShiftRepository shiftRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditService auditService;

    public record ShiftRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Use HH:mm format.") String startTime,
            @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Use HH:mm format.") String endTime,
            @Min(0) int gracePeriodMinutes,
            @Min(0) int breakDurationMinutes,
            @NotEmpty List<String> workingDays,
            Boolean active
    ) {}

    public record AssignShiftRequest(@NotEmpty List<String> employeeIds) {}

    @PostMapping
    public ResponseEntity<Shift> create(@Valid @RequestBody ShiftRequest req,
                                        @AuthenticationPrincipal UserPrincipal actor) {
        String code = req.code().trim().toUpperCase(Locale.ROOT);
        String name = req.name().trim();
        if (shiftRepository.existsByCode(code)) {
            throw ApiException.conflict("Shift code already exists: " + code);
        }
        if (shiftRepository.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("Shift name already exists: " + name);
        }
        Instant now = Instant.now();
        Shift saved = shiftRepository.save(Shift.builder()
                .code(code)
                .name(name)
                .startTime(req.startTime())
                .endTime(req.endTime())
                .gracePeriodMinutes(req.gracePeriodMinutes())
                .breakDurationMinutes(req.breakDurationMinutes())
                .workingDays(req.workingDays().stream().map(d -> d.trim().toUpperCase(Locale.ROOT)).toList())
                .active(req.active() == null || req.active())
                .createdAt(now)
                .updatedAt(now)
                .build());
        auditService.record(actor, "SHIFT_CREATED", "shifts", saved.getId(), Map.of("code", code, "name", name));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    public List<Shift> list() {
        return shiftRepository.findAll();
    }

    @PutMapping("/{id}")
    public Shift update(@PathVariable String id,
                        @Valid @RequestBody ShiftRequest req,
                        @AuthenticationPrincipal UserPrincipal actor) {
        Shift existing = shiftRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Shift not found: " + id));
        String code = req.code().trim().toUpperCase(Locale.ROOT);
        String name = req.name().trim();
        if (!existing.getCode().equals(code) && shiftRepository.existsByCode(code)) {
            throw ApiException.conflict("Shift code already exists: " + code);
        }
        if (!existing.getName().equalsIgnoreCase(name) && shiftRepository.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("Shift name already exists: " + name);
        }
        existing.setCode(code);
        existing.setName(name);
        existing.setStartTime(req.startTime());
        existing.setEndTime(req.endTime());
        existing.setGracePeriodMinutes(req.gracePeriodMinutes());
        existing.setBreakDurationMinutes(req.breakDurationMinutes());
        existing.setWorkingDays(req.workingDays().stream().map(d -> d.trim().toUpperCase(Locale.ROOT)).toList());
        if (req.active() != null) {
            existing.setActive(req.active());
        }
        existing.setUpdatedAt(Instant.now());
        Shift saved = shiftRepository.save(existing);
        auditService.record(actor, "SHIFT_UPDATED", "shifts", saved.getId(), Map.of("code", code));
        return saved;
    }

    @PostMapping("/{id}/assign")
    public Map<String, Object> assignEmployees(@PathVariable String id,
                                               @Valid @RequestBody AssignShiftRequest req,
                                               @AuthenticationPrincipal UserPrincipal actor) {
        Shift shift = shiftRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Shift not found: " + id));
        int updated = 0;
        for (String empId : req.employeeIds()) {
            Employee emp = employeeRepository.findByEmployeeId(empId.trim().toUpperCase(Locale.ROOT))
                    .or(() -> employeeRepository.findById(empId.trim()))
                    .orElseThrow(() -> ApiException.notFound("Employee not found: " + empId));
            emp.setShiftId(shift.getId());
            emp.setUpdatedAt(Instant.now());
            employeeRepository.save(emp);
            updated++;
        }
        auditService.record(actor, "SHIFT_ASSIGNED", "shifts", shift.getId(),
                Map.of("count", updated, "employeeIds", req.employeeIds()));
        return Map.of("shiftId", shift.getId(), "assignedCount", updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id,
                                       @AuthenticationPrincipal UserPrincipal actor) {
        Shift existing = shiftRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Shift not found: " + id));
        shiftRepository.delete(existing);
        auditService.record(actor, "SHIFT_DELETED", "shifts", id, Map.of("code", existing.getCode()));
        return ResponseEntity.noContent().build();
    }
}
