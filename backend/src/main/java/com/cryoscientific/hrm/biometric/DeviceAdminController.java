package com.cryoscientific.hrm.biometric;

import com.cryoscientific.hrm.attendance.AttendanceService;
import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.auth.UserPrincipal;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * HR_ADMIN endpoints to register biometric terminals, inspect captured raw logs,
 * and map ZKTeco device user IDs to CryoHRM employee IDs.
 */
@RestController
@RequestMapping("/api/biometric")
@RequiredArgsConstructor
public class DeviceAdminController {

    private final DeviceRepository deviceRepository;
    private final DeviceUserRepository deviceUserRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final MachineLogRepository machineLogRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceService attendanceService;
    private final AdmsCommandQueue commandQueue;
    private final AuditService auditService;

    public record RegisterDeviceRequest(
            @NotBlank String serialNumber,
            @NotBlank String deviceName,
            String model,
            String location,
            List<String> allowedIps
    ) {}

    public record MapDeviceUserRequest(
            @NotBlank String internalEmployeeId
    ) {}

    public record DeviceStatusRequest(boolean active) {}

    @PostMapping("/devices")
    public ResponseEntity<Device> registerDevice(@Valid @RequestBody RegisterDeviceRequest request,
                                                 @AuthenticationPrincipal UserPrincipal actor) {
        String sn = request.serialNumber().trim();
        if (deviceRepository.existsBySerialNumber(sn)) {
            throw ApiException.conflict("Device already registered: " + sn);
        }
        Instant now = Instant.now();
        Device device = Device.builder()
                .serialNumber(sn)
                .deviceName(request.deviceName().trim())
                .model(request.model() == null || request.model().isBlank() ? "ProBio Plus" : request.model().trim())
                .location(request.location())
                .allowedIps(request.allowedIps())
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        Device saved = deviceRepository.save(device);
        auditService.record(actor, "DEVICE_REGISTERED", "devices", saved.getId(), Map.of("serialNumber", sn));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/devices/{id}/status")
    public Device updateDeviceStatus(@PathVariable String id,
                                     @RequestBody DeviceStatusRequest request,
                                     @AuthenticationPrincipal UserPrincipal actor) {
        Device device = deviceRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Device not found: " + id));
        device.setActive(request.active());
        device.setUpdatedAt(Instant.now());
        Device saved = deviceRepository.save(device);
        auditService.record(actor, "DEVICE_STATUS_CHANGED", "devices", saved.getId(),
                Map.of("serialNumber", device.getSerialNumber(), "active", request.active()));
        return saved;
    }

    @GetMapping("/devices")
    public List<Device> listDevices() {
        return deviceRepository.findAll();
    }

    /**
     * Quick live diagnostic snapshot for checking whether the terminal is actively polling Render,
     * how many commands are waiting in queue, and the last 10 machine events.
     */
    @GetMapping("/diagnostics")
    public Map<String, Object> diagnostics() {
        Instant now = Instant.now();
        List<Map<String, Object>> deviceStats = deviceRepository.findAll().stream().map(d -> {
            long secondsSinceHeartbeat = d.getLastHeartbeatAt() == null
                    ? -1
                    : java.time.Duration.between(d.getLastHeartbeatAt(), now).getSeconds();
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("serialNumber", d.getSerialNumber());
            m.put("deviceName", d.getDeviceName());
            m.put("active", d.isActive());
            m.put("online", secondsSinceHeartbeat >= 0 && secondsSinceHeartbeat < 300);
            m.put("lastHeartbeatAt", d.getLastHeartbeatAt());
            m.put("secondsSinceHeartbeat", secondsSinceHeartbeat);
            m.put("pendingCommands", commandQueue.pendingCount(d.getSerialNumber()));
            m.put("attLogStamp", d.getAttLogStamp());
            m.put("operLogStamp", d.getOperLogStamp());
            m.put("reportedUserCount", d.getReportedUserCount());
            m.put("reportedTransactionCount", d.getReportedTransactionCount());
            return m;
        }).toList();

        return Map.of(
                "serverTime", now,
                "devices", deviceStats,
                "syncedDeviceUsers", deviceUserRepository.count(),
                "recentMachineLogs", machineLogRepository.findTop200ByOrderByCreatedAtDesc().stream().limit(10).toList()
        );
    }

    /**
     * Resets attLogStamp / operLogStamp to "0" so the terminal re-uploads logs/users on next handshake.
     */
    @PostMapping("/devices/{id}/reset-stamps")
    public Device resetStamps(@PathVariable String id, @AuthenticationPrincipal UserPrincipal actor) {
        Device device = deviceRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Device not found: " + id));
        device.setAttLogStamp("0");
        device.setOperLogStamp("0");
        device.setUpdatedAt(Instant.now());
        Device saved = deviceRepository.save(device);
        commandQueue.enqueue(device.getSerialNumber(), "INFO");
        commandQueue.enqueue(device.getSerialNumber(), "CHECK");
        commandQueue.enqueue(device.getSerialNumber(), "DATA QUERY USERINFO");
        auditService.record(actor, "DEVICE_SYNC_REQUESTED", "devices", saved.getId(),
                Map.of("summary", "Reset ADMS stamps to 0 and requested full re-sync for " + device.getSerialNumber()));
        return saved;
    }

    /**
     * Queues a standard ADMS command asking all active terminals (or one specific SN)
     * to push their enrolled USERINFO list on the next GET /iclock/getrequest poll.
     */
    @PostMapping("/sync-users")
    public Map<String, Object> syncUsersFromDevices(@RequestParam(required = false) String serialNumber,
                                                    @AuthenticationPrincipal UserPrincipal actor) {
        List<Device> targets = (serialNumber != null && !serialNumber.isBlank())
                ? deviceRepository.findBySerialNumber(serialNumber.trim()).map(List::of).orElse(List.of())
                : deviceRepository.findAll().stream().filter(Device::isActive).toList();

        if (targets.isEmpty()) {
            throw ApiException.notFound("No active registered biometric terminal found.");
        }

        for (Device dev : targets) {
            commandQueue.enqueue(dev.getSerialNumber(), "DATA QUERY USERINFO");
            commandQueue.enqueue(dev.getSerialNumber(), "CHECK");
        }

        auditService.record(actor, "DEVICE_SYNC_REQUESTED", "devices",
                targets.size() == 1 ? targets.getFirst().getSerialNumber() : "ALL",
                Map.of("summary", "Requested user sync from " + targets.size() + " terminal(s)"));

        return Map.of(
                "queuedDevices", targets.stream().map(Device::getSerialNumber).toList(),
                "message", "Sync requested. The terminal will push enrolled users within a few seconds."
        );
    }

    /**
     * Manually invokes an immediate ADMS handshake (INFO + CHECK + USERINFO query) for active terminals.
     */
    @PostMapping("/handshake")
    public Map<String, Object> triggerHandshake(@RequestParam(required = false) String serialNumber,
                                                @AuthenticationPrincipal UserPrincipal actor) {
        List<Device> targets = (serialNumber != null && !serialNumber.isBlank())
                ? deviceRepository.findBySerialNumber(serialNumber.trim()).map(List::of).orElse(List.of())
                : deviceRepository.findAll().stream().filter(Device::isActive).toList();

        if (targets.isEmpty()) {
            throw ApiException.notFound("No active registered biometric terminal found.");
        }

        for (Device dev : targets) {
            commandQueue.enqueue(dev.getSerialNumber(), "INFO");
            commandQueue.enqueue(dev.getSerialNumber(), "CHECK");
            commandQueue.enqueue(dev.getSerialNumber(), "DATA QUERY USERINFO");
        }

        auditService.record(actor, "DEVICE_SYNC_REQUESTED", "devices",
                targets.size() == 1 ? targets.getFirst().getSerialNumber() : "ALL",
                Map.of("summary", "Manual handshake invoked for " + targets.size() + " terminal(s)"));

        return Map.of(
                "queuedDevices", targets.stream().map(Device::getSerialNumber).toList(),
                "message", "Handshake queued. Terminal will refresh status and push enrolled users shortly."
        );
    }

    @GetMapping("/attendance-logs")
    public List<AttendanceLog> recentRawLogs() {
        return attendanceLogRepository.findTop100ByOrderByServerReceivedAtDesc();
    }

    @GetMapping("/machine-logs")
    public List<MachineLog> listMachineLogs(
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String eventType
    ) {
        boolean hasSn = serialNumber != null && !serialNumber.isBlank();
        boolean hasType = eventType != null && !eventType.isBlank();
        if (hasSn && hasType) {
            return machineLogRepository.findTop200BySerialNumberAndEventTypeOrderByCreatedAtDesc(
                    serialNumber.trim(), eventType.trim().toUpperCase(Locale.ROOT));
        }
        if (hasSn) {
            return machineLogRepository.findTop200BySerialNumberOrderByCreatedAtDesc(serialNumber.trim());
        }
        if (hasType) {
            return machineLogRepository.findTop200ByEventTypeOrderByCreatedAtDesc(
                    eventType.trim().toUpperCase(Locale.ROOT));
        }
        return machineLogRepository.findTop200ByOrderByCreatedAtDesc();
    }

    @GetMapping("/device-users")
    public List<DeviceUser> listDeviceUsers(
            @RequestParam(required = false) DeviceUser.LinkStatus status
    ) {
        return status != null ? deviceUserRepository.findByLinkStatus(status) : deviceUserRepository.findAll();
    }

    @PostMapping("/device-users/{id}/map")
    public Map<String, Object> mapDeviceUser(@PathVariable String id,
                                             @Valid @RequestBody MapDeviceUserRequest request,
                                             @AuthenticationPrincipal UserPrincipal actor) {
        DeviceUser deviceUser = deviceUserRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Device user not found: " + id));

        String employeeId = request.internalEmployeeId().trim().toUpperCase(Locale.ROOT);
        if (!employeeRepository.existsByEmployeeId(employeeId)) {
            throw ApiException.badRequest("No employee exists with employeeId: " + employeeId);
        }

        deviceUser.setInternalEmployeeId(employeeId);
        deviceUser.setLinkStatus(DeviceUser.LinkStatus.LINKED);
        deviceUser.setMappedBy(actor.email());
        deviceUser.setMappedAt(Instant.now());
        deviceUser.setUpdatedAt(Instant.now());
        DeviceUser saved = deviceUserRepository.save(deviceUser);

        // Reconcile historical raw logs for this (deviceSerialNumber, deviceUserId) without altering rawPayload
        List<AttendanceLog> unlinkedLogs = attendanceLogRepository
                .findByDeviceSerialNumberAndDeviceUserId(deviceUser.getDeviceSerialNumber(), deviceUser.getDeviceUserId());
        int reconciled = 0;
        for (AttendanceLog logEntry : unlinkedLogs) {
            if (logEntry.getInternalEmployeeId() == null || logEntry.getInternalEmployeeId().isBlank()) {
                logEntry.setInternalEmployeeId(employeeId);
                attendanceLogRepository.save(logEntry);
                reconciled++;
            }
        }

        if (reconciled > 0) {
            attendanceService.processDateForEmployee(employeeId,
                    java.time.LocalDate.now(attendanceService.getOrgZone()));
        }

        auditService.record(actor, "DEVICE_USER_MAPPED", "device_users", saved.getId(),
                Map.of("deviceUserId", deviceUser.getDeviceUserId(), "employeeId", employeeId, "reconciledLogs", reconciled));

        return Map.of("deviceUser", saved, "reconciledLogs", reconciled);
    }

    @PostMapping("/device-users/{id}/unlink")
    public DeviceUser unlinkDeviceUser(@PathVariable String id,
                                       @AuthenticationPrincipal UserPrincipal actor) {
        DeviceUser deviceUser = deviceUserRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Device user not found: " + id));
        String prevEmpId = deviceUser.getInternalEmployeeId();
        deviceUser.setInternalEmployeeId(null);
        deviceUser.setLinkStatus(DeviceUser.LinkStatus.UNLINKED);
        deviceUser.setMappedBy(null);
        deviceUser.setMappedAt(null);
        deviceUser.setUpdatedAt(Instant.now());
        DeviceUser saved = deviceUserRepository.save(deviceUser);
        auditService.record(actor, "DEVICE_USER_UNLINKED", "device_users", saved.getId(),
                Map.of("summary", "Unlinked Machine ID " + deviceUser.getDeviceUserId()
                                + (prevEmpId != null ? " from " + prevEmpId : ""),
                        "deviceUserId", deviceUser.getDeviceUserId()));
        return saved;
    }
}
