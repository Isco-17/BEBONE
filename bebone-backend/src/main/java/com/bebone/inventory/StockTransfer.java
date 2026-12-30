package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "stock_transfers")
public class StockTransfer {
    public enum Status { DRAFT, PENDING_APPROVAL, APPROVED, POSTED, CANCELLED, REJECTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 80)
    private String reference;
    @Column(name = "source_warehouse_id", nullable = false)
    private Long sourceWarehouseId;
    @Column(name = "destination_warehouse_id", nullable = false)
    private Long destinationWarehouseId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "source_reference", length = 120)
    private String sourceReference;
    @Column(length = 500)
    private String reason;
    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;
    @Column(name = "approved_by")
    private Long approvedBy;
    @Column(name = "posted_at")
    private OffsetDateTime postedAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "approval_comments", length = 500)
    private String approvalComments;
    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;
    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;
    @Column(name = "rejected_by")
    private Long rejectedBy;
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;
    @OneToMany(mappedBy = "transfer", cascade = CascadeType.ALL, orphanRemoval = true)
    private java.util.List<StockTransferLine> lines = new java.util.ArrayList<>();

    protected StockTransfer() {}

    public StockTransfer(String reference, Long sourceWarehouseId, Long destinationWarehouseId,
                         String sourceReference, String reason, Long requestedBy) {
        this(reference, sourceWarehouseId, destinationWarehouseId, sourceReference, reason,
                requestedBy, Status.POSTED);
    }

    public StockTransfer(String reference, Long sourceWarehouseId, Long destinationWarehouseId,
                         String sourceReference, String reason, Long requestedBy, Status status) {
        this.reference = reference;
        this.sourceWarehouseId = sourceWarehouseId;
        this.destinationWarehouseId = destinationWarehouseId;
        this.status = status;
        this.sourceReference = sourceReference;
        this.reason = reason;
        this.requestedBy = requestedBy;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        if (status == Status.POSTED) {
            this.approvedBy = requestedBy;
            this.postedAt = now;
            this.approvedAt = now;
        }
        this.createdAt = now;
    }

    public void addLine(StockTransferLine line) {
        lines.add(line);
        line.setTransfer(this);
    }

    public void submit() {
        this.status = Status.PENDING_APPROVAL;
        this.submittedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public void post(Long approvedBy, String comments) {
        this.status = Status.POSTED;
        this.approvedBy = approvedBy;
        this.approvalComments = comments;
        this.approvedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.postedAt = this.approvedAt;
    }

    public void reject(Long rejectedBy, String reason) {
        this.status = Status.REJECTED;
        this.rejectedBy = rejectedBy;
        this.rejectionReason = reason;
    }

    public void cancel() { this.status = Status.CANCELLED; }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Long getSourceWarehouseId() { return sourceWarehouseId; }
    public Long getDestinationWarehouseId() { return destinationWarehouseId; }
    public Status getStatus() { return status; }
    public String getSourceReference() { return sourceReference; }
    public String getReason() { return reason; }
    public Long getRequestedBy() { return requestedBy; }
    public Long getApprovedBy() { return approvedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public String getApprovalComments() { return approvalComments; }
    public OffsetDateTime getSubmittedAt() { return submittedAt; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public Long getRejectedBy() { return rejectedBy; }
    public String getRejectionReason() { return rejectionReason; }
    public java.util.List<StockTransferLine> getLines() { return lines; }
}
