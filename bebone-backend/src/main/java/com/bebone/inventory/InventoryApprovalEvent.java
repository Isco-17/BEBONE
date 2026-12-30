package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "inventory_approval_events")
public class InventoryApprovalEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType;
    @Column(name = "entity_id", nullable = false)
    private Long entityId;
    @Column(name = "entity_reference", nullable = false, length = 80)
    private String entityReference;
    @Column(nullable = false, length = 40)
    private String action;
    @Column(name = "actor_id", nullable = false)
    private Long actorId;
    @Column(length = 1000)
    private String comments;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected InventoryApprovalEvent() {}

    public InventoryApprovalEvent(String entityType, Long entityId, String entityReference,
                                  String action, Long actorId, String comments) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.entityReference = entityReference;
        this.action = action;
        this.actorId = actorId;
        this.comments = comments;
        this.createdAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public String getEntityReference() { return entityReference; }
    public String getAction() { return action; }
    public Long getActorId() { return actorId; }
    public String getComments() { return comments; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
