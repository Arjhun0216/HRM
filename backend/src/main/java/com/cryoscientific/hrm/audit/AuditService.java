package com.cryoscientific.hrm.audit;

import com.cryoscientific.hrm.auth.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public void record(UserPrincipal actor, String action, String collection, String targetId, Map<String, Object> details) {
        AuditLog entry = AuditLog.builder()
                .actorUserId(actor != null ? actor.id() : "SYSTEM")
                .actorEmail(actor != null ? actor.email() : "system@cryohrm.local")
                .actorRole(actor != null ? actor.role().name() : "SYSTEM")
                .action(action)
                .targetCollection(collection)
                .targetId(targetId)
                .details(details)
                .createdAt(Instant.now())
                .build();
        auditLogRepository.save(entry);
    }
}
