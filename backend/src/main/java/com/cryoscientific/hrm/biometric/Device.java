package com.cryoscientific.hrm.biometric;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

/**
 * Registered ZKTeco biometric terminal (collection: "devices").
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "devices")
public class Device {

    @Id
    private String id;

    // Hardware serial number reported as ?SN=... by ZKTeco firmware
    @Indexed(unique = true)
    private String serialNumber;

    private String deviceName;

    @Builder.Default
    private String model = "ProBio Plus";

    private String location;

    private String firmwareVersion;

    private String pushProtocolVersion;

    // Reported by the terminal in POST /iclock/cdata?table=options
    private Integer reportedUserCount;

    private Integer reportedTransactionCount;

    private String reportedDeviceIp;

    // Optional allowlist of source IPs (office static IP / VPN / reverse proxy)
    private List<String> allowedIps;

    // Optional shared secret token if your firmware or reverse proxy appends one
    private String authTokenHash;

    @Builder.Default
    private boolean active = true;

    // Last acknowledged ADMS push stamps (used in GET /iclock/cdata handshake)
    @Builder.Default
    private String attLogStamp = "0";

    @Builder.Default
    private String operLogStamp = "0";

    private Instant lastHeartbeatAt;

    private Instant lastAttendanceAt;

    private String lastQuerySummary;

    private String lastError;

    private Instant createdAt;

    private Instant updatedAt;
}
