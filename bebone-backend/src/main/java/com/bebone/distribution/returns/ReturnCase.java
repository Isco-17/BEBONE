package com.bebone.distribution.returns;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "return_cases")
public class ReturnCase {
    public enum Status { REQUESTED, RECEIVED, UNDER_INSPECTION, PARTIALLY_ACCEPTED, ACCEPTED, REJECTED, CLOSED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "return_number", nullable = false, unique = true, length = 80)
    private String returnNumber;
    @Column(name = "sales_order_id", nullable = false)
    private Long salesOrderId;
    @Column(name = "consignment_id")
    private Long consignmentId;
    @Column(name = "customer_id", nullable = false)
    private Long customerId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.REQUESTED;
    @Column(nullable = false, length = 1000)
    private String reason;
    @Column(length = 1000)
    private String notes;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "received_by")
    private Long receivedBy;
    @Column(name = "received_at")
    private OffsetDateTime receivedAt;
    @Column(name = "inspected_by")
    private Long inspectedBy;
    @Column(name = "inspected_at")
    private OffsetDateTime inspectedAt;
    @Column(name = "posted_by")
    private Long postedBy;
    @Column(name = "posted_at")
    private OffsetDateTime postedAt;
    @Column(name = "closed_by")
    private Long closedBy;
    @Column(name = "closed_at")
    private OffsetDateTime closedAt;
    @Column(name = "close_reason", length = 1000)
    private String closeReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "returnCase", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ReturnCaseLine> lines = new ArrayList<>();

    protected ReturnCase() {}

    public ReturnCase(String returnNumber, Long salesOrderId, Long consignmentId, Long customerId, Long warehouseId,
                      String reason, String notes, Long createdBy) {
        this.returnNumber = returnNumber;
        this.salesOrderId = salesOrderId;
        this.consignmentId = consignmentId;
        this.customerId = customerId;
        this.warehouseId = warehouseId;
        this.reason = reason;
        this.notes = notes;
        this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(ReturnCaseLine line) { lines.add(line); line.setReturnCase(this); }
    public void markReceived(Long actorId) { this.status = Status.RECEIVED; this.receivedBy = actorId; this.receivedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markUnderInspection(Long actorId) { this.status = Status.UNDER_INSPECTION; this.inspectedBy = actorId; this.inspectedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markAccepted(boolean partial, Long actorId) { this.status = partial ? Status.PARTIALLY_ACCEPTED : Status.ACCEPTED; this.inspectedBy = actorId; this.inspectedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markRejected(Long actorId) { this.status = Status.REJECTED; this.inspectedBy = actorId; this.inspectedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markPosted(Long actorId) { this.postedBy = actorId; this.postedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void close(Long actorId, String reason) { this.status = Status.CLOSED; this.closedBy = actorId; this.closedAt = OffsetDateTime.now(ZoneOffset.UTC); this.closeReason = reason; }

    public Long getId() { return id; }
    public String getReturnNumber() { return returnNumber; }
    public Long getSalesOrderId() { return salesOrderId; }
    public Long getConsignmentId() { return consignmentId; }
    public Long getCustomerId() { return customerId; }
    public Long getWarehouseId() { return warehouseId; }
    public Status getStatus() { return status; }
    public String getReason() { return reason; }
    public String getNotes() { return notes; }
    public Long getCreatedBy() { return createdBy; }
    public Long getReceivedBy() { return receivedBy; }
    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public Long getInspectedBy() { return inspectedBy; }
    public OffsetDateTime getInspectedAt() { return inspectedAt; }
    public Long getPostedBy() { return postedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public Long getClosedBy() { return closedBy; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public String getCloseReason() { return closeReason; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<ReturnCaseLine> getLines() { return lines; }
}
