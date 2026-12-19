package com.cryoscientific.hrm.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "audit_logs")
public class AuditLog {

    @Id
    private String id;

    private String actorUserId;
    private String actorEmail;
    private String actorRole;

    @Indexed
    private String action;

    private String targetCollection;
    private String targetId;
    private Map<String, Object> details;

    @Indexed
    private Instant createdAt;
}
