package com.cryoscientific.hrm.biometric;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Immutable raw biometric transaction log (collection: "attendance_logs").
 * Preserves the exact payload pushed by the ZKTeco terminal BEFORE any interpretation.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "attendance_logs")
@CompoundIndex(name = "idx_att_emp_time", def = "{'internalEmployeeId': 1, 'serverReceivedAt': -1}")
@CompoundIndex(name = "idx_att_dev_time", def = "{'deviceSerialNumber': 1, 'serverReceivedAt': -1}")
public class AttendanceLog {

    @Id
    private String id;

    // SHA-256 hash preventing duplicate transaction storage on device retries
    @Indexed(unique = true)
    private String dedupKey;

    private String deviceSerialNumber;

    private String deviceUserId;

    // Null if the device user has not yet been mapped to an Employee
    private String internalEmployeeId;

    // Exact raw strings preserved from device firmware (meaning verified against real ProBio Plus traffic)
    private String tableType;
    private String deviceLocalTimeRaw;
    private String punchStatusRaw;
    private String verifyTypeRaw;
    private String workCodeRaw;

    // Verbatim line or body received from the device
    private String rawPayload;

    // Exact query string received (helps verify firmware protocol version during Step 6b)
    private String queryString;

    private String sourceIp;

    private Instant serverReceivedAt;

    // Set in Step 6b once the real ProBio Plus format is confirmed
    private String parseStatus;
}
