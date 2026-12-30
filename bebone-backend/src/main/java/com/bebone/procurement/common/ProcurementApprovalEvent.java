package com.bebone.procurement.common;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "procurement_approval_events")
public class ProcurementApprovalEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "document_type", nullable = false, length = 40)
    private String documentType;
    @Column(name = "document_id", nullable = false)
    private Long documentId;
    @Column(name = "document_reference", length = 80)
    private String documentReference;
    @Column(nullable = false, length = 40)
    private String action;
    @Column(name = "actor_id", nullable = false)
    private Long actorId;
    @Column(name = "actor_username", length = 80)
    private String actorUsername;
    @Column(length = 1000)
    private String comment;
    @Column(length = 40)
    private String stage;
    @Column(name = "action_at", nullable = false)
    private OffsetDateTime actionAt;

    protected ProcurementApprovalEvent() {}

    public ProcurementApprovalEvent(String documentType, Long documentId, String documentReference,
                                    String action, Long actorId, String actorUsername, String comment) {
        this(documentType, documentId, documentReference, action, actorId, actorUsername, comment, null);
    }

    public ProcurementApprovalEvent(String documentType, Long documentId, String documentReference,
                                    String action, Long actorId, String actorUsername, String comment, String stage) {
        this.documentType = documentType;
        this.documentId = documentId;
        this.documentReference = documentReference;
        this.action = action;
        this.actorId = actorId;
        this.actorUsername = actorUsername;
        this.comment = comment;
        this.stage = stage;
        this.actionAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getDocumentType() { return documentType; }
    public Long getDocumentId() { return documentId; }
    public String getDocumentReference() { return documentReference; }
    public String getAction() { return action; }
    public Long getActorId() { return actorId; }
    public String getActorUsername() { return actorUsername; }
    public String getComment() { return comment; }
    public String getStage() { return stage; }
    public OffsetDateTime getActionAt() { return actionAt; }
}
