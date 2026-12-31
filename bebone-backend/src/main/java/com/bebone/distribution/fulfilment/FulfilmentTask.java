package com.bebone.distribution.fulfilment;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "fulfilment_tasks")
public class FulfilmentTask {
    public enum Status { PENDING, RELEASED, PICKING, PICKED, PARTIALLY_PICKED, PACKED, PARTIALLY_PACKED, CANCELLED, COMPLETED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "task_number", nullable = false, unique = true, length = 80)
    private String taskNumber;
    @Column(name = "sales_order_id", nullable = false)
    private Long salesOrderId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.PENDING;
    @Column(name = "assigned_to")
    private Long assignedTo;
    @Column(length = 1000)
    private String notes;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "released_by")
    private Long releasedBy;
    @Column(name = "released_at")
    private OffsetDateTime releasedAt;
    @Column(name = "completed_at")
    private OffsetDateTime completedAt;
    @Column(name = "cancelled_by")
    private Long cancelledBy;
    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "task", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<FulfilmentTaskLine> lines = new ArrayList<>();

    protected FulfilmentTask() {}

    public FulfilmentTask(String taskNumber, Long salesOrderId, Long warehouseId, Long assignedTo,
                          String notes, Long createdBy) {
        this.taskNumber = taskNumber;
        this.salesOrderId = salesOrderId;
        this.warehouseId = warehouseId;
        this.assignedTo = assignedTo;
        this.notes = notes;
        this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }

    public void addLine(FulfilmentTaskLine line) { lines.add(line); line.setTask(this); }
    public void assignTo(Long userId) { this.assignedTo = userId; }
    public void release(Long actorId) { this.status = Status.RELEASED; this.releasedBy = actorId; this.releasedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markPicking() { this.status = Status.PICKING; }
    public void markPicked(boolean partial) { this.status = partial ? Status.PARTIALLY_PICKED : Status.PICKED; }
    public void markPacked(boolean partial) { this.status = partial ? Status.PARTIALLY_PACKED : Status.PACKED; }
    public void complete() { this.status = Status.COMPLETED; this.completedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void cancel(Long actorId, String reason) { this.status = Status.CANCELLED; this.cancelledBy = actorId; this.cancelledAt = OffsetDateTime.now(ZoneOffset.UTC); this.cancelReason = reason; }

    public Long getId() { return id; }
    public String getTaskNumber() { return taskNumber; }
    public Long getSalesOrderId() { return salesOrderId; }
    public Long getWarehouseId() { return warehouseId; }
    public Status getStatus() { return status; }
    public Long getAssignedTo() { return assignedTo; }
    public String getNotes() { return notes; }
    public Long getCreatedBy() { return createdBy; }
    public Long getReleasedBy() { return releasedBy; }
    public OffsetDateTime getReleasedAt() { return releasedAt; }
    public OffsetDateTime getCompletedAt() { return completedAt; }
    public Long getCancelledBy() { return cancelledBy; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<FulfilmentTaskLine> getLines() { return lines; }
}
