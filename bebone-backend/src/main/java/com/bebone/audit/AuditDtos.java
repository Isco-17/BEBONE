package com.bebone.audit;

import java.time.OffsetDateTime;
import java.util.Map;

public final class AuditDtos {
    private AuditDtos() {}

    public record AuditEventResponse(
        Long id,
        Long actorId,
        String actorUsername,
        String action,
        String entityType,
        String entityId,
        OffsetDateTime occurredAt,
        String summary,
        Map<String, Object> beforeAfterSummary,
        String ipAddress,
        String correlationId,
        String prevHash,
        String entryHash
    ) {
        public static AuditEventResponse from(AuditEvent e) {
            return new AuditEventResponse(e.getId(), e.getActorId(), e.getActorUsername(), e.getAction(),
                    e.getEntityType(), e.getEntityId(), e.getOccurredAt(), e.getSummary(),
                    e.getBeforeAfterSummary(), e.getIpAddress(), e.getCorrelationId(),
                    e.getPrevHash(), e.getEntryHash());
        }
    }

    public record IntegrityReport(boolean valid, long checkedEvents, Long brokenAtId) {}
}
