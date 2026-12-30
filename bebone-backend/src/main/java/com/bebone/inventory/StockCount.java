package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "stock_counts")
public class StockCount {
    public enum Status { DRAFT, SUBMITTED, POSTED, CANCELLED, REJECTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 80)
    private String reference;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "source_reference", length = 120)
    private String sourceReference;
    @Column(length = 1000)
    private String notes;
    @Column(name = "counted_by", nullable = false)
    private Long countedBy;
    @Column(name = "approved_by")
    private Long approvedBy;
    @Column(name = "count_date", nullable = false)
    private OffsetDateTime countDate;
    @Column(name = "posted_at")
    private OffsetDateTime postedAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "approval_comments", length = 1000)
    private String approvalComments;
    @Column(name = "rejected_by")
    private Long rejectedBy;
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;
    @OneToMany(mappedBy = "count", cascade = CascadeType.ALL, orphanRemoval = true)
    private java.util.List<StockCountLine> lines = new java.util.ArrayList<>();

    protected StockCount() {}

    public StockCount(String reference, Long warehouseId, String sourceReference, String notes,
                      Long countedBy, OffsetDateTime countDate) {
        this.reference = reference;
        this.warehouseId = warehouseId;
        this.status = Status.DRAFT;
        this.sourceReference = sourceReference;
        this.notes = notes;
        this.countedBy = countedBy;
        this.countDate = countDate == null ? OffsetDateTime.now(java.time.ZoneOffset.UTC) : countDate;
        this.createdAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public void addLine(StockCountLine line) {
        lines.add(line);
        line.setCount(this);
    }

    public void submit() { this.status = Status.SUBMITTED; }
    public void post(Long approvedBy, String comments) {
        this.status = Status.POSTED;
        this.approvedBy = approvedBy;
        this.approvalComments = comments;
        this.postedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }
    public void reject(Long rejectedBy, String reason) {
        this.status = Status.REJECTED;
        this.rejectedBy = rejectedBy;
        this.rejectionReason = reason;
    }
    public void cancel() { this.status = Status.CANCELLED; }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Long getWarehouseId() { return warehouseId; }
    public Status getStatus() { return status; }
    public String getSourceReference() { return sourceReference; }
    public String getNotes() { return notes; }
    public Long getCountedBy() { return countedBy; }
    public Long getApprovedBy() { return approvedBy; }
    public OffsetDateTime getCountDate() { return countDate; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public String getApprovalComments() { return approvalComments; }
    public Long getRejectedBy() { return rejectedBy; }
    public String getRejectionReason() { return rejectionReason; }
    public java.util.List<StockCountLine> getLines() { return lines; }
}
