package com.cryoscientific.hrm.biometric;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Persisted ZKTeco terminal activity log (collection: "machine_logs").
 * Gives HR a clean, dedicated view of everything the attendance machine does
 * without needing access to the server console.
 * Auto-expires after 30 days via MongoDB TTL index.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "machine_logs")
public class MachineLog {

    @Id
    private String id;

    @Indexed
    private String serialNumber;

    // HANDSHAKE, OPTIONS_SYNC, DATA_RECEIVED, USER_SYNCED, COMMAND_SENT,
    // COMMAND_ACK, TEMPLATE_SKIPPED, REJECTED, ENDPOINT_OTHER, HEARTBEAT
    @Indexed
    private String eventType;

    private String endpoint;

    private String sourceIp;

    private String summary;

    private String queryString;

    // Short non-biometric preview only (templates are always redacted)
    private String payloadPreview;

    @Indexed(expireAfter = "30d")
    private Instant createdAt;
}
