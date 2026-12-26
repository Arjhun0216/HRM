package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
public class NotificationController {

    private final DeviceTokenRepository deviceTokenRepository;
    private final EmployeeRepository employeeRepository;
    private final PushNotificationService pushNotificationService;

    public record RegisterTokenRequest(
            @NotBlank String token,
            String platform
    ) {}

    public record UnregisterTokenRequest(
            @NotBlank String token
    ) {}

    public record TestPushRequest(
            String title,
            String body
    ) {}

    @PostMapping("/api/me/push-token")
    public Map<String, Object> registerToken(@AuthenticationPrincipal UserPrincipal principal,
                                             @Valid @RequestBody RegisterTokenRequest req) {
        String token = req.token().trim();
        String deptId = null;
        if (principal.employeeId() != null && !principal.employeeId().isBlank()) {
            deptId = employeeRepository.findByEmployeeId(principal.employeeId())
                    .map(Employee::getDepartmentId)
                    .orElse(null);
        }

        DeviceToken dt = deviceTokenRepository.findByToken(token)
                .orElseGet(() -> DeviceToken.builder().token(token).build());
        dt.setUserId(principal.id());
        dt.setEmployeeId(principal.employeeId());
        dt.setRole(principal.role());
        dt.setDepartmentId(deptId);
        dt.setPlatform(req.platform() != null && !req.platform().isBlank() ? req.platform().trim() : "android");
        dt.setUpdatedAt(Instant.now());
        deviceTokenRepository.save(dt);
        log.info("[PUSH] Registered device token for user={} empId={} role={} deptId={} (firebaseEnabled={})",
                principal.username(), principal.employeeId(), principal.role(), deptId, pushNotificationService.isEnabled());

        return Map.of("registered", true, "pushEnabled", pushNotificationService.isEnabled());
    }

    @DeleteMapping("/api/me/push-token")
    public ResponseEntity<Void> unregisterToken(@RequestBody(required = false) UnregisterTokenRequest req,
                                                @AuthenticationPrincipal UserPrincipal principal) {
        if (req != null && req.token() != null && !req.token().isBlank()) {
            deviceTokenRepository.deleteByToken(req.token().trim());
        } else if (principal != null) {
            deviceTokenRepository.deleteByUserId(principal.id());
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/notifications/status")
    public Map<String, Object> status() {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("firebaseConfigured", pushNotificationService.isEnabled());
        res.put("registeredDevices", deviceTokenRepository.count());
        res.put("lastError", pushNotificationService.getLastError());
        return res;
    }

    @PostMapping("/api/notifications/test")
    public Map<String, Object> sendTest(@AuthenticationPrincipal UserPrincipal actor,
                                        @RequestBody(required = false) TestPushRequest req) {
        String title = (req != null && req.title() != null && !req.title().isBlank())
                ? req.title().trim()
                : "CryoHRM Test Notification";
        String body = (req != null && req.body() != null && !req.body().isBlank())
                ? req.body().trim()
                : "Push notifications are working on your Android device!";
        int sent = pushNotificationService.sendTestToUser(actor.id(), title, body);
        return Map.of(
                "firebaseConfigured", pushNotificationService.isEnabled(),
                "sentCount", sent
        );
    }
}
