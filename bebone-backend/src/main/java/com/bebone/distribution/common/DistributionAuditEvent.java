package com.bebone.distribution.common;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "distribution_audit_events")
public class DistributionAuditEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "entity_type", nullable = false, length = 60)
    private String entityType;
    @Column(name = "entity_id", nullable = false)
    private Long entityId;
    @Column(name = "entity_reference", length = 80)
    private String entityReference;
    @Column(nullable = false, length = 60)
    private String action;
    @Column(name = "actor_id", nullable = false)
    private Long actorId;
    @Column(name = "actor_username", length = 80)
    private String actorUsername;
    @Column(length = 2000)
    private String details;
    @Column(name = "action_at", nullable = false, updatable = false)
    private OffsetDateTime actionAt;

    protected DistributionAuditEvent() {}

    public DistributionAuditEvent(String entityType, Long entityId, String entityReference,
                                  String action, Long actorId, String actorUsername, String details) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.entityReference = entityReference;
        this.action = action;
        this.actorId = actorId;
        this.actorUsername = actorUsername;
        this.details = details;
        this.actionAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public String getEntityReference() { return entityReference; }
    public String getAction() { return action; }
    public Long getActorId() { return actorId; }
    public String getActorUsername() { return actorUsername; }
    public String getDetails() { return details; }
    public OffsetDateTime getActionAt() { return actionAt; }
}
