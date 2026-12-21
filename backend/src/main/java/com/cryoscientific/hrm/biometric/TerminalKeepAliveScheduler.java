package com.cryoscientific.hrm.biometric;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Invokes a periodic terminal handshake every 5 minutes:
 *  - Enqueues ADMS "INFO" command so active ZKTeco terminals refresh options & heartbeat.
 *  - Optionally sends a keep-alive GET to APP_KEEPALIVE_URL (or RENDER_EXTERNAL_URL)/api/health
 *    to help prevent idle spin-down on hosted environments.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TerminalKeepAliveScheduler {

    private final DeviceRepository deviceRepository;
    private final AdmsCommandQueue commandQueue;
    private final MachineLogRepository machineLogRepository;
    private final IclockController iclockController;

    @Value("${app.keepalive.url:${RENDER_EXTERNAL_URL:}}")
    private String keepAliveBaseUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Scheduled(fixedRate = 5_000L)
    public void finalizeUserSyncSessions() {
        iclockController.finalizeCompletedSyncSessions();
    }

    @Scheduled(initialDelay = 60_000L, fixedRate = 300_000L)
    public void runFiveMinuteHandshake() {
        List<Device> activeDevices = deviceRepository.findAll().stream()
                .filter(Device::isActive)
                .toList();

        for (Device dev : activeDevices) {
            String sn = dev.getSerialNumber();
            if (sn == null || sn.isBlank()) {
                continue;
            }
            commandQueue.enqueue(sn, "INFO");
            log.info("[KEEPALIVE] Queued 5-min handshake (INFO) for SN={}", sn);
            try {
                machineLogRepository.save(MachineLog.builder()
                        .serialNumber(sn.trim())
                        .eventType("HANDSHAKE")
                        .endpoint("SCHEDULED /iclock/getrequest")
                        .sourceIp("SYSTEM")
                        .summary("Scheduled 5-minute terminal handshake requested (" + dev.getDeviceName() + ")")
                        .createdAt(Instant.now())
                        .build());
            } catch (Exception ex) {
                log.warn("[KEEPALIVE] Failed to log scheduled handshake: {}", ex.getMessage());
            }
        }

        pingSelfHealthIfConfigured();
    }

    private void pingSelfHealthIfConfigured() {
        if (keepAliveBaseUrl == null || keepAliveBaseUrl.isBlank()) {
            return;
        }
        String cleanBase = keepAliveBaseUrl.trim().replaceAll("/+$", "");
        String healthUrl = cleanBase + "/api/health";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(healthUrl))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            log.info("[KEEPALIVE] Pinged {} -> HTTP {}", healthUrl, response.statusCode());
        } catch (Exception ex) {
            log.warn("[KEEPALIVE] Self-ping to {} failed: {}", healthUrl, ex.getMessage());
        }
    }
}
