package com.bebone.audit;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.OffsetDateTime;
import java.util.Map;

@Entity
@Table(name = "audit_events")
public class AuditEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "actor_id")
    private Long actorId;
    @Column(name = "actor_username", length = 80)
    private String actorUsername;
    @Column(nullable = false, length = 80)
    private String action;
    @Column(name = "entity_type", nullable = false, length = 80)
    private String entityType;
    @Column(name = "entity_id", length = 80)
    private String entityId;
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private OffsetDateTime occurredAt;
    @Column(length = 1000)
    private String summary;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_after_summary", columnDefinition = "jsonb")
    private Map<String, Object> beforeAfterSummary;
    @Column(name = "ip_address", length = 64)
    private String ipAddress;
    @Column(name = "correlation_id", length = 80)
    private String correlationId;
    @Column(name = "prev_hash", length = 64, updatable = false)
    private String prevHash;
    @Column(name = "entry_hash", length = 64, updatable = false)
    private String entryHash;

    protected AuditEvent() {}

    public AuditEvent(Long actorId, String actorUsername, String action, String entityType, String entityId,
                      String summary, Map<String, Object> beforeAfterSummary, String ipAddress, String correlationId) {
        this.actorId = actorId;
        this.actorUsername = actorUsername;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.occurredAt = OffsetDateTime.now(java.time.ZoneOffset.UTC)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        this.summary = summary;
        this.beforeAfterSummary = beforeAfterSummary;
        this.ipAddress = ipAddress;
        this.correlationId = correlationId;
    }

    public void assignChainHashes(String prevHash, String entryHash) {
        this.prevHash = prevHash;
        this.entryHash = entryHash;
    }

    public String getPrevHash() { return prevHash; }
    public String getEntryHash() { return entryHash; }

    public Long getId() { return id; }
    public Long getActorId() { return actorId; }
    public String getActorUsername() { return actorUsername; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public String getSummary() { return summary; }
    public Map<String, Object> getBeforeAfterSummary() { return beforeAfterSummary; }
    public String getIpAddress() { return ipAddress; }
    public String getCorrelationId() { return correlationId; }
}
