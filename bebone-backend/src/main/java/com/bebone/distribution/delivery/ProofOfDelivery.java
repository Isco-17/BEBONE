package com.bebone.distribution.delivery;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "proof_of_delivery")
public class ProofOfDelivery {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "consignment_id", nullable = false)
    private Long consignmentId;
    @Column(name = "delivery_attempt_id")
    private Long deliveryAttemptId;
    @Column(name = "evidence_type", nullable = false, length = 60)
    private String evidenceType;
    @Column(name = "evidence_reference", nullable = false, length = 500)
    private String evidenceReference;
    @Column(name = "recipient_name", length = 160)
    private String recipientName;
    @Column(name = "recipient_contact", length = 120)
    private String recipientContact;
    @Column(name = "captured_at")
    private OffsetDateTime capturedAt;
    @Column(length = 1000)
    private String notes;
    @Column(name = "recorded_by", nullable = false)
    private Long recordedBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ProofOfDelivery() {}

    public ProofOfDelivery(Long consignmentId, Long deliveryAttemptId, String evidenceType, String evidenceReference,
                           String recipientName, String recipientContact, OffsetDateTime capturedAt,
                           String notes, Long recordedBy) {
        this.consignmentId = consignmentId;
        this.deliveryAttemptId = deliveryAttemptId;
        this.evidenceType = evidenceType;
        this.evidenceReference = evidenceReference;
        this.recipientName = recipientName;
        this.recipientContact = recipientContact;
        this.capturedAt = capturedAt;
        this.notes = notes;
        this.recordedBy = recordedBy;
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public Long getConsignmentId() { return consignmentId; }
    public Long getDeliveryAttemptId() { return deliveryAttemptId; }
    public String getEvidenceType() { return evidenceType; }
    public String getEvidenceReference() { return evidenceReference; }
    public String getRecipientName() { return recipientName; }
    public String getRecipientContact() { return recipientContact; }
    public OffsetDateTime getCapturedAt() { return capturedAt; }
    public String getNotes() { return notes; }
    public Long getRecordedBy() { return recordedBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
