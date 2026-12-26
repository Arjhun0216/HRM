package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.auth.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Stores registered Android FCM push tokens for authenticated CryoHRM users.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "device_tokens")
public class DeviceToken {

    @Id
    private String id;

    @Indexed(unique = true)
    private String token;

    @Indexed
    private String userId;

    @Indexed
    private String employeeId;

    @Indexed
    private Role role;

    @Indexed
    private String departmentId;

    @Builder.Default
    private String platform = "android";

    private Instant updatedAt;
}
