package com.cryoscientific.hrm.biometric;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Maps a user enrolled on a ZKTeco device to an internal CryoHRM employee.
 * NO fingerprint templates or face biometric data are stored here.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "device_users")
@CompoundIndex(name = "uq_device_user", def = "{'deviceSerialNumber': 1, 'deviceUserId': 1}", unique = true)
public class DeviceUser {

    public enum LinkStatus {
        UNLINKED,
        LINKED,
        IGNORED
    }

    @Id
    private String id;

    private String deviceSerialNumber;

    // The PIN / User ID enrolled directly on the ProBio Plus terminal
    private String deviceUserId;

    private String deviceUserName;

    // Links to Employee.employeeId (e.g., "CSS-001"). Null while UNLINKED.
    private String internalEmployeeId;

    @Builder.Default
    private LinkStatus linkStatus = LinkStatus.UNLINKED;

    private String mappedBy;

    private Instant mappedAt;

    private Instant lastSeenOnDeviceAt;

    // Tracks the last actual attendance punch timestamp (distinguishes "registered only" vs "has logged in")
    private Instant lastPunchAt;

    private Instant createdAt;

    private Instant updatedAt;
}
