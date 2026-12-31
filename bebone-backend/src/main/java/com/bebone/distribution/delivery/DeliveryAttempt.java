package com.bebone.distribution.delivery;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "delivery_attempts")
public class DeliveryAttempt {
    public enum Status { SCHEDULED, IN_PROGRESS, SUCCESSFUL, PARTIAL, FAILED, REFUSED, RESCHEDULED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "consignment_id", nullable = false)
    private Long consignmentId;
    @Column(name = "attempt_number", nullable = false)
    private Integer attemptNumber;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;
    @Column(name = "attempted_at", nullable = false)
    private OffsetDateTime attemptedAt;
    @Column(name = "outcome_notes", length = 1000)
    private String outcomeNotes;
    @Column(name = "failure_reason", length = 500)
    private String failureReason;
    @Column(name = "recipient_name", length = 160)
    private String recipientName;
    @Column(name = "recipient_reference", length = 160)
    private String recipientReference;
    @Column(name = "recorded_by", nullable = false)
    private Long recordedBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<DeliveryAttemptLine> lines = new ArrayList<>();

    protected DeliveryAttempt() {}

    public DeliveryAttempt(Long consignmentId, Integer attemptNumber, Status status, OffsetDateTime attemptedAt,
                           String outcomeNotes, String failureReason, String recipientName, String recipientReference,
                           Long recordedBy) {
        this.consignmentId = consignmentId;
        this.attemptNumber = attemptNumber;
        this.status = status;
        this.attemptedAt = attemptedAt == null ? OffsetDateTime.now(ZoneOffset.UTC) : attemptedAt;
        this.outcomeNotes = outcomeNotes;
        this.failureReason = failureReason;
        this.recipientName = recipientName;
        this.recipientReference = recipientReference;
        this.recordedBy = recordedBy;
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public void addLine(DeliveryAttemptLine line) { lines.add(line); line.setAttempt(this); }

    public Long getId() { return id; }
    public Long getConsignmentId() { return consignmentId; }
    public Integer getAttemptNumber() { return attemptNumber; }
    public Status getStatus() { return status; }
    public OffsetDateTime getAttemptedAt() { return attemptedAt; }
    public String getOutcomeNotes() { return outcomeNotes; }
    public String getFailureReason() { return failureReason; }
    public String getRecipientName() { return recipientName; }
    public String getRecipientReference() { return recipientReference; }
    public Long getRecordedBy() { return recordedBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public List<DeliveryAttemptLine> getLines() { return lines; }
}
