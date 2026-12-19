package com.cryoscientific.hrm.biometric;

import com.cryoscientific.hrm.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ZKTeco ADMS / Push Ver 3.0 receiver endpoints.
 * Target device: ProBio Plus (ZAM180-NF40VB-Ver4.0.9, Push Ver 3.0 6S-20240829).
 *
 * Security & data rules:
 *  - Rejects unregistered/inactive devices (unless ADMS_ALLOW_UNREGISTERED=true during local capture).
 *  - Rejects biometric template uploads (FP/FACE/BIODATA/USERPIC) so templates never enter MongoDB.
 *  - Stores immutable raw payloads + raw status/verify codes WITHOUT inventing meanings.
 *  - Auto-registers unseen device user IDs as UNLINKED in "device_users" for HR mapping.
 */
@Slf4j
@RestController
@RequestMapping("/iclock")
@RequiredArgsConstructor
public class IclockController {

    private final DeviceRepository deviceRepository;
    private final DeviceUserRepository deviceUserRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final MachineLogRepository machineLogRepository;
    private final AuditService auditService;
    private final AdmsCommandQueue commandQueue;
    private final AdmsPayloadParser parser = new AdmsPayloadParser();
    private final ConcurrentHashMap<String, Instant> lastHeartbeatLogAt = new ConcurrentHashMap<>();

    @Value("${app.adms.allow-unregistered:false}")
    private boolean allowUnregistered;

    /**
     * Device handshake / configuration exchange.
     * For Push Ver 3.0 devices sending options=all, responds with standard plain-text config block.
     */
    @GetMapping(value = "/cdata", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> cdataHandshake(
            @RequestParam(value = "SN", required = false) String sn,
            @RequestParam(value = "options", required = false) String options,
            @RequestParam(value = "pushver", required = false) String pushVer,
            HttpServletRequest request
    ) {
        String sourceIp = extractClientIp(request);
        String query = request.getQueryString();
        log.info("[ADMS] GET /iclock/cdata SN={} options={} pushver={} ip={} query={}",
                sn, options, pushVer, sourceIp, query);

        Optional<Device> deviceOpt = authorizeDevice(sn, sourceIp);
        if (deviceOpt.isEmpty() && !allowUnregistered) {
            recordMachineLog(sn, "REJECTED", "GET /iclock/cdata", sourceIp,
                    "Handshake rejected (unregistered/inactive device)", query, null);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("ERROR: UNREGISTERED_DEVICE");
        }

        recordMachineLog(sn, "HANDSHAKE", "GET /iclock/cdata", sourceIp,
                "Terminal completed connection handshake" + (pushVer != null && !pushVer.isBlank() ? " (protocol " + pushVer + ")" : ""),
                query, null);

        String attStamp = "0";
        String operStamp = "0";
        Instant now = Instant.now();

        if (deviceOpt.isPresent()) {
            Device device = deviceOpt.get();
            device.setLastHeartbeatAt(now);
            device.setLastQuerySummary(query);
            if (pushVer != null && !pushVer.isBlank()) {
                device.setPushProtocolVersion(pushVer);
            }
            attStamp = nonBlankOrDefault(device.getAttLogStamp(), "0");
            operStamp = nonBlankOrDefault(device.getOperLogStamp(), "0");
            device.setUpdatedAt(now);
            deviceRepository.save(device);
        }

        if ("all".equalsIgnoreCase(options) || (pushVer != null && !pushVer.isBlank())) {
            String effectiveSn = (sn == null || sn.isBlank()) ? "UNKNOWN" : sn.trim();
            String protoVer = nonBlankOrDefault(pushVer, "2.4.1");
            String response = """
                    GET OPTION FROM: %s
                    ATTLOGStamp=%s
                    OPERLOGStamp=%s
                    ATTPHOTOStamp=None
                    ErrorDelay=60
                    Delay=10
                    TransTimes=00:00;23:59
                    TransInterval=1
                    TransFlag=TransData AttLog OpLog
                    Realtime=1
                    Encrypt=None
                    PushProtVer=%s
                    """.formatted(effectiveSn, attStamp, operStamp, protoVer);
            return ResponseEntity.ok(response);
        }

        return ResponseEntity.ok("OK");
    }

    /**
     * Receives attendance logs, real-time logs, user metadata, and operation logs.
     */
    @PostMapping(value = "/cdata", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> receiveData(
            @RequestParam(value = "SN", required = false) String sn,
            @RequestParam(value = "table", required = false) String table,
            @RequestParam(value = "Stamp", required = false) String stamp,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request
    ) {
        String sourceIp = extractClientIp(request);
        String query = request.getQueryString();
        String safeBody = rawBody == null ? "" : rawBody;

        log.info("[ADMS] POST /iclock/cdata SN={} table={} Stamp={} ip={} query={} bytes={}",
                sn, table, stamp, sourceIp, query, safeBody.length());
        if (!parser.isBiometricTemplateTable(table) && !"options".equalsIgnoreCase(table) && !safeBody.isBlank()) {
            String preview = safeBody.length() > 300 ? safeBody.substring(0, 300) + "..." : safeBody;
            log.info("[ADMS] Payload preview (SN={}, table={}): {}", sn, table, preview.replace("\r", "").replace("\n", " | "));
        }

        Optional<Device> deviceOpt = authorizeDevice(sn, sourceIp);
        if (deviceOpt.isEmpty() && !allowUnregistered) {
            recordMachineLog(sn, "REJECTED", "POST /iclock/cdata", sourceIp,
                    "Data push rejected (unregistered/inactive terminal)", query, null);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("ERROR: UNREGISTERED_DEVICE");
        }

        // Immediately acknowledge and discard pure biometric template tables (FP/FACE/BIODATA/USERPIC)
        if (parser.isBiometricTemplateTable(table)) {
            log.info("[ADMS] Skipped biometric template table={} from SN={} (not stored in MongoDB)", table, sn);
            recordMachineLog(sn, "TEMPLATE_SKIPPED", "POST /iclock/cdata", sourceIp,
                    "Skipped biometric template upload (table=" + table + ")", query, "[REDACTED]");
            return ResponseEntity.ok("OK");
        }

        // Update device metadata from table=options instead of polluting attendance_logs
        if ("options".equalsIgnoreCase(table)) {
            Instant now = Instant.now();
            deviceOpt.ifPresent(device -> {
                String prevFw = device.getFirmwareVersion();
                String prevIp = device.getReportedDeviceIp();
                Integer prevUsers = device.getReportedUserCount();
                updateDeviceFromOptions(device, safeBody, now, query);
                deviceRepository.save(device);
                recordMachineLog(sn, "OPTIONS_SYNC", "POST /iclock/cdata", sourceIp,
                        "Options synced: FW=" + nonBlankOrDefault(device.getFirmwareVersion(), "-")
                                + ", Users=" + device.getReportedUserCount()
                                + ", Txns=" + device.getReportedTransactionCount(),
                        query, null);
                if (!Objects.equals(prevFw, device.getFirmwareVersion())
                        || !Objects.equals(prevIp, device.getReportedDeviceIp())
                        || !Objects.equals(prevUsers, device.getReportedUserCount())) {
                    auditService.record(null, "DEVICE_UPDATED", "devices", device.getId(), Map.of(
                            "summary", "Device " + device.getDeviceName() + " (" + device.getSerialNumber() + ") synced configuration",
                            "serialNumber", device.getSerialNumber(),
                            "ip", String.valueOf(device.getReportedDeviceIp()),
                            "userCount", String.valueOf(device.getReportedUserCount())
                    ));
                }
            });
            log.info("[ADMS] Updated device metadata from table=options for SN={}", sn);
            return ResponseEntity.ok("OK");
        }

        Instant now = Instant.now();
        String effectiveSn = (sn == null || sn.isBlank()) ? "UNKNOWN" : sn.trim();

        int savedLogs = 0;
        int skippedTemplates = 0;
        int syncedUsers = 0;
        int operLogs = 0;
        String firstUserDesc = null;
        String firstAttDesc = null;

        for (String line : safeBody.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            AdmsPayloadParser.ParsedLine parsed = parser.parseLine(table, trimmed);

            if (parsed.kind() == AdmsPayloadParser.RecordKind.IGNORED_BIOMETRIC_TEMPLATE) {
                skippedTemplates++;
                continue;
            }

            if (parsed.kind() == AdmsPayloadParser.RecordKind.DEVICE_USER) {
                boolean isNew = upsertDeviceUser(effectiveSn, parsed.deviceUserId(), parsed.deviceUserName(), now).created();
                String display = (parsed.deviceUserName() != null && !parsed.deviceUserName().isBlank())
                        ? parsed.deviceUserName() + " (PIN " + parsed.deviceUserId() + ")"
                        : "PIN " + parsed.deviceUserId();
                if (firstUserDesc == null) {
                    firstUserDesc = display;
                }
                if (isNew) {
                    auditService.record(null, "DEVICE_USER_SYNCED", "device_users", parsed.deviceUserId(),
                            Map.of("summary", "New user registered on terminal: " + display,
                                    "deviceSerialNumber", effectiveSn,
                                    "deviceUserId", parsed.deviceUserId()));
                }
                syncedUsers++;
                continue;
            }

            if (parsed.kind() == AdmsPayloadParser.RecordKind.OPERLOG) {
                operLogs++;
            }

            // Ensure any device user ID seen in attendance exists as UNLINKED (so HR can map them!)
            String linkedEmployeeId = null;
            if (parsed.deviceUserId() != null) {
                UpsertResult upserted = upsertDeviceUser(effectiveSn, parsed.deviceUserId(), null, now);
                if (upserted.user().getLinkStatus() == DeviceUser.LinkStatus.LINKED) {
                    linkedEmployeeId = upserted.user().getInternalEmployeeId();
                }
                if (parsed.kind() == AdmsPayloadParser.RecordKind.ATTENDANCE && firstAttDesc == null) {
                    String who = linkedEmployeeId != null ? linkedEmployeeId : "PIN " + parsed.deviceUserId();
                    firstAttDesc = who + (parsed.deviceLocalTimeRaw() != null ? " at " + parsed.deviceLocalTimeRaw() : "");
                }
            }

            // Deduplicate identical raw lines per device & table
            String dedupKey = sha256(effectiveSn + "|" + (table == null ? "" : table) + "|" + trimmed);
            if (attendanceLogRepository.existsByDedupKey(dedupKey)) {
                continue;
            }

            AttendanceLog entry = AttendanceLog.builder()
                    .dedupKey(dedupKey)
                    .deviceSerialNumber(effectiveSn)
                    .deviceUserId(parsed.deviceUserId())
                    .internalEmployeeId(linkedEmployeeId)
                    .tableType(table)
                    .deviceLocalTimeRaw(parsed.deviceLocalTimeRaw())
                    .punchStatusRaw(parsed.punchStatusRaw())
                    .verifyTypeRaw(parsed.verifyTypeRaw())
                    .workCodeRaw(parsed.workCodeRaw())
                    .rawPayload(parsed.rawLine())
                    .queryString(query)
                    .sourceIp(sourceIp)
                    .serverReceivedAt(now)
                    .parseStatus(parsed.parseStatus())
                    .build();

            try {
                attendanceLogRepository.save(entry);
                savedLogs++;
            } catch (DuplicateKeyException ignored) {
                // Concurrent retry safely deduplicated
            }
        }

        if (deviceOpt.isPresent()) {
            Device device = deviceOpt.get();
            device.setLastHeartbeatAt(now);
            device.setLastQuerySummary(query);
            if (savedLogs > 0) {
                device.setLastAttendanceAt(now);
            }
            if (stamp != null && !stamp.isBlank()) {
                if ("OPERLOG".equalsIgnoreCase(table)) {
                    device.setOperLogStamp(stamp.trim());
                } else {
                    device.setAttLogStamp(stamp.trim());
                }
            }
            device.setUpdatedAt(now);
            deviceRepository.save(device);
        }

        log.info("[ADMS] Processed SN={} table={}: savedLogs={}, syncedUsers={}, operLogs={}, skippedTemplates={}",
                effectiveSn, table, savedLogs, syncedUsers, operLogs, skippedTemplates);

        // Record clear human-readable event type & description (raw payload kept out of UI summary)
        if (syncedUsers > 0) {
            String desc = syncedUsers == 1 && firstUserDesc != null
                    ? "User synced from terminal: " + firstUserDesc
                    : syncedUsers + " user(s) synced from terminal";
            recordMachineLog(effectiveSn, "USER_SYNCED", "POST /iclock/cdata", sourceIp, desc, query, null);
        } else if (firstAttDesc != null && savedLogs > 0) {
            String desc = savedLogs == 1
                    ? "Attendance punch recorded for " + firstAttDesc
                    : savedLogs + " attendance punches recorded (latest: " + firstAttDesc + ")";
            recordMachineLog(effectiveSn, "ATTENDANCE_PUNCH", "POST /iclock/cdata", sourceIp, desc, query, null);
        } else if (skippedTemplates > 0 && savedLogs == 0 && operLogs == 0) {
            recordMachineLog(effectiveSn, "TEMPLATE_SKIPPED", "POST /iclock/cdata", sourceIp,
                    "Skipped " + skippedTemplates + " biometric template upload(s) (not stored for privacy)",
                    query, null);
        } else if (operLogs > 0) {
            recordMachineLog(effectiveSn, "OPERLOG", "POST /iclock/cdata", sourceIp,
                    "Terminal operation log received (" + operLogs + " event" + (operLogs == 1 ? "" : "s") + ")",
                    query, null);
        } else if (savedLogs > 0) {
            recordMachineLog(effectiveSn, "DATA_RECEIVED", "POST /iclock/cdata", sourceIp,
                    "Received " + savedLogs + " record(s) from terminal (table=" + nonBlankOrDefault(table, "-") + ")",
                    query, null);
        }

        return ResponseEntity.ok("OK");
    }

    @GetMapping(value = "/getrequest", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getRequest(
            @RequestParam(value = "SN", required = false) String sn,
            HttpServletRequest request
    ) {
        String sourceIp = extractClientIp(request);
        String query = request.getQueryString();
        log.info("[ADMS] GET /iclock/getrequest SN={} ip={} query={}", sn, sourceIp, query);

        Optional<Device> deviceOpt = authorizeDevice(sn, sourceIp);
        if (deviceOpt.isEmpty() && !allowUnregistered) {
            recordMachineLog(sn, "REJECTED", "GET /iclock/getrequest", sourceIp,
                    "Poll rejected (unregistered/inactive terminal)", query, null);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("ERROR: UNREGISTERED_DEVICE");
        }

        deviceOpt.ifPresent(device -> {
            device.setLastHeartbeatAt(Instant.now());
            device.setLastQuerySummary(query);
            device.setUpdatedAt(Instant.now());
            deviceRepository.save(device);
        });

        if (sn != null && !sn.isBlank()) {
            Optional<String> nextCmd = commandQueue.pollNext(sn);
            if (nextCmd.isPresent()) {
                log.info("[ADMS] Sending command to SN={}: {}", sn, nextCmd.get());
                String friendlyCmd = nextCmd.get().contains("DATA QUERY USERINFO")
                        ? "Requested terminal to send all enrolled users"
                        : "Sent sync command to terminal";
                recordMachineLog(sn, "COMMAND_SENT", "GET /iclock/getrequest", sourceIp,
                        friendlyCmd, query, null);
                return ResponseEntity.ok(nextCmd.get());
            }

            // Throttle idle empty heartbeats to at most once every 60 seconds per device
            Instant now = Instant.now();
            Instant last = lastHeartbeatLogAt.get(sn.trim());
            if (last == null || last.isBefore(now.minusSeconds(60))) {
                lastHeartbeatLogAt.put(sn.trim(), now);
                recordMachineLog(sn, "HEARTBEAT", "GET /iclock/getrequest", sourceIp,
                        "Terminal online heartbeat", query, null);
            }
        }

        return ResponseEntity.ok("OK");
    }

    @RequestMapping(
            value = "/devicecmd",
            method = {RequestMethod.GET, RequestMethod.POST},
            produces = MediaType.TEXT_PLAIN_VALUE
    )
    public ResponseEntity<String> deviceCmd(
            @RequestParam(value = "SN", required = false) String sn,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request
    ) {
        String sourceIp = extractClientIp(request);
        log.info("[ADMS] {} /iclock/devicecmd SN={} ip={} query={} body={}",
                request.getMethod(), sn, sourceIp, request.getQueryString(), rawBody);

        Optional<Device> deviceOpt = authorizeDevice(sn, sourceIp);
        if (deviceOpt.isEmpty() && !allowUnregistered) {
            recordMachineLog(sn, "REJECTED", request.getMethod() + " /iclock/devicecmd", sourceIp,
                    "Command ack rejected (unregistered/inactive device)", request.getQueryString(), null);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("ERROR: UNREGISTERED_DEVICE");
        }
        recordMachineLog(sn, "COMMAND_ACK", request.getMethod() + " /iclock/devicecmd", sourceIp,
                "Terminal confirmed command execution", request.getQueryString(), null);
        return ResponseEntity.ok("OK");
    }

    /**
     * Diagnostic logger for Push Ver 3.0 endpoints we haven't finalized yet
     * (e.g., /iclock/registry, /iclock/ping, /iclock/push, /iclock/fdata).
     */
    @RequestMapping(value = "/**", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> unknownIclockEndpoint(
            @RequestParam(value = "SN", required = false) String sn,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request
    ) {
        String sourceIp = extractClientIp(request);
        log.warn("[ADMS-OTHER] {} {} SN={} ip={} query={} body={}",
                request.getMethod(), request.getRequestURI(), sn, sourceIp, request.getQueryString(), rawBody);

        recordMachineLog(sn, "ENDPOINT_OTHER", request.getMethod() + " " + request.getRequestURI(), sourceIp,
                "Other terminal endpoint called: " + request.getRequestURI(), request.getQueryString(), null);

        Optional<Device> deviceOpt = authorizeDevice(sn, sourceIp);
        if (deviceOpt.isEmpty() && !allowUnregistered) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("ERROR: UNREGISTERED_DEVICE");
        }
        return ResponseEntity.ok("OK");
    }

    private record UpsertResult(DeviceUser user, boolean created) {}

    private UpsertResult upsertDeviceUser(String sn, String deviceUserId, String deviceUserName, Instant now) {
        Optional<DeviceUser> existingOpt = deviceUserRepository
                .findByDeviceSerialNumberAndDeviceUserId(sn, deviceUserId);

        if (existingOpt.isPresent()) {
            DeviceUser existing = existingOpt.get();
            existing.setLastSeenOnDeviceAt(now);
            if (deviceUserName != null && !deviceUserName.isBlank()) {
                existing.setDeviceUserName(deviceUserName);
            }
            existing.setUpdatedAt(now);
            return new UpsertResult(deviceUserRepository.save(existing), false);
        }

        DeviceUser created = DeviceUser.builder()
                .deviceSerialNumber(sn)
                .deviceUserId(deviceUserId)
                .deviceUserName(deviceUserName)
                .linkStatus(DeviceUser.LinkStatus.UNLINKED)
                .lastSeenOnDeviceAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            return new UpsertResult(deviceUserRepository.save(created), true);
        } catch (DuplicateKeyException ex) {
            DeviceUser existing = deviceUserRepository.findByDeviceSerialNumberAndDeviceUserId(sn, deviceUserId)
                    .orElseThrow(() -> ex);
            return new UpsertResult(existing, false);
        }
    }

    private Optional<Device> authorizeDevice(String sn, String sourceIp) {
        if (sn == null || sn.isBlank()) {
            return Optional.empty();
        }
        Optional<Device> deviceOpt = deviceRepository.findBySerialNumber(sn.trim());
        if (deviceOpt.isEmpty()) {
            log.warn("[ADMS] Unregistered device SN={} from ip={}", sn, sourceIp);
            return Optional.empty();
        }
        Device device = deviceOpt.get();
        if (!device.isActive()) {
            log.warn("[ADMS] Inactive device SN={} blocked", sn);
            return Optional.empty();
        }
        if (device.getAllowedIps() != null && !device.getAllowedIps().isEmpty()
                && !device.getAllowedIps().contains(sourceIp)) {
            log.warn("[ADMS] Device SN={} rejected from unauthorized ip={}", sn, sourceIp);
            return Optional.empty();
        }
        return Optional.of(device);
    }

    private void updateDeviceFromOptions(Device device, String optionsBody, Instant now, String query) {
        for (String pair : optionsBody.split(",")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = pair.substring(0, eq).trim();
            String val = pair.substring(eq + 1).trim();
            switch (key) {
                case "FWVersion" -> device.setFirmwareVersion(val);
                case "PushVersion" -> device.setPushProtocolVersion(val);
                case "IPAddress" -> device.setReportedDeviceIp(val);
                case "UserCount" -> device.setReportedUserCount(parseIntOrNull(val));
                case "TransactionCount" -> device.setReportedTransactionCount(parseIntOrNull(val));
                default -> { /* ignore other device capability flags */ }
            }
        }
        device.setLastHeartbeatAt(now);
        device.setLastQuerySummary(query);
        device.setUpdatedAt(now);
    }

    private Integer parseIntOrNull(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void recordMachineLog(String sn, String eventType, String endpoint, String sourceIp,
                                  String summary, String queryString, String payloadPreview) {
        try {
            machineLogRepository.save(MachineLog.builder()
                    .serialNumber(sn == null || sn.isBlank() ? "UNKNOWN" : sn.trim())
                    .eventType(eventType)
                    .endpoint(endpoint)
                    .sourceIp(sourceIp)
                    .summary(summary)
                    .queryString(queryString)
                    .payloadPreview(payloadPreview)
                    .createdAt(Instant.now())
                    .build());
        } catch (Exception ex) {
            log.warn("Failed to persist machine log: {}", ex.getMessage());
        }
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
