package com.bebone.procurement.requisition;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "purchase_requisitions")
public class PurchaseRequisition {
    public enum Status { DRAFT, SUBMITTED, RETURNED, APPROVED, REJECTED, CONVERTED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "requisition_number", nullable = false, unique = true, length = 80)
    private String requisitionNumber;
    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;
    @Column(length = 120)
    private String department;
    @Column(name = "required_by")
    private LocalDate requiredBy;
    @Column(length = 1000)
    private String justification;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.DRAFT;
    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;
    @Column(name = "approved_by")
    private Long approvedBy;
    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;
    @Column(name = "decision_comment", length = 1000)
    private String decisionComment;
    @Column(name = "converted_po_id")
    private Long convertedPoId;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "requisition", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PurchaseRequisitionLine> lines = new ArrayList<>();

    protected PurchaseRequisition() {}

    public PurchaseRequisition(String requisitionNumber, Long requestedBy, String department,
                               LocalDate requiredBy, String justification) {
        this.requisitionNumber = requisitionNumber;
        this.requestedBy = requestedBy;
        this.department = department;
        this.requiredBy = requiredBy;
        this.justification = justification;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(PurchaseRequisitionLine line) { lines.add(line); line.setRequisition(this); }
    public void clearLines() { lines.clear(); }
    public void update(String department, LocalDate requiredBy, String justification) {
        this.department = department; this.requiredBy = requiredBy; this.justification = justification;
    }
    public void submit() { this.status = Status.SUBMITTED; this.submittedAt = OffsetDateTime.now(ZoneOffset.UTC); this.decisionComment = null; }
    public void approve(Long actorId, String comment) { this.status = Status.APPROVED; this.approvedBy = actorId; this.approvedAt = OffsetDateTime.now(ZoneOffset.UTC); this.decisionComment = comment; }
    public void reject(Long actorId, String comment) { this.status = Status.REJECTED; this.approvedBy = actorId; this.approvedAt = OffsetDateTime.now(ZoneOffset.UTC); this.decisionComment = comment; }
    public void returnForCorrection(Long actorId, String comment) { this.status = Status.RETURNED; this.approvedBy = actorId; this.approvedAt = OffsetDateTime.now(ZoneOffset.UTC); this.decisionComment = comment; }
    public void markConverted(Long poId) { this.status = Status.CONVERTED; this.convertedPoId = poId; }
    public void cancel() { this.status = Status.CANCELLED; }

    public Long getId() { return id; }
    public String getRequisitionNumber() { return requisitionNumber; }
    public Long getRequestedBy() { return requestedBy; }
    public String getDepartment() { return department; }
    public LocalDate getRequiredBy() { return requiredBy; }
    public String getJustification() { return justification; }
    public Status getStatus() { return status; }
    public OffsetDateTime getSubmittedAt() { return submittedAt; }
    public Long getApprovedBy() { return approvedBy; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public String getDecisionComment() { return decisionComment; }
    public Long getConvertedPoId() { return convertedPoId; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<PurchaseRequisitionLine> getLines() { return lines; }
}
