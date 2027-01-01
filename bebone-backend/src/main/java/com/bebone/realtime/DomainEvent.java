package com.bebone.realtime;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "domain_events")
public class DomainEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "event_type", nullable = false, length = 120)
    private String eventType;
    @Column(name = "entity_type", nullable = false, length = 80)
    private String entityType;
    @Column(name = "entity_id", length = 120)
    private String entityId;
    @Column(name = "warehouse_id")
    private Long warehouseId;
    @Column(name = "actor_id")
    private Long actorId;
    @Column(name = "actor_username", length = 120)
    private String actorUsername;
    @Column(length = 500)
    private String summary;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", columnDefinition = "jsonb")
    private Map<String, Object> details;
    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    protected DomainEvent() {}

    public DomainEvent(String eventType, String entityType, String entityId, Long warehouseId,
                       Long actorId, String actorUsername, String summary, Map<String, Object> details) {
        this.eventType = eventType;
        this.entityType = entityType;
        this.entityId = entityId;
        this.warehouseId = warehouseId;
        this.actorId = actorId;
        this.actorUsername = actorUsername;
        this.summary = summary;
        this.details = details;
        this.occurredAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getEventType() { return eventType; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getActorId() { return actorId; }
    public String getActorUsername() { return actorUsername; }
    public String getSummary() { return summary; }
    public Map<String, Object> getDetails() { return details; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
}
