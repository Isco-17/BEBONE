package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "stock_transfers")
public class StockTransfer {
    public enum Status { POSTED, CANCELLED }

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
    @Column(name = "posted_at", nullable = false)
    private OffsetDateTime postedAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @OneToMany(mappedBy = "transfer", cascade = CascadeType.ALL, orphanRemoval = true)
    private java.util.List<StockTransferLine> lines = new java.util.ArrayList<>();

    protected StockTransfer() {}

    public StockTransfer(String reference, Long sourceWarehouseId, Long destinationWarehouseId,
                         String sourceReference, String reason, Long requestedBy) {
        this.reference = reference;
        this.sourceWarehouseId = sourceWarehouseId;
        this.destinationWarehouseId = destinationWarehouseId;
        this.status = Status.POSTED;
        this.sourceReference = sourceReference;
        this.reason = reason;
        this.requestedBy = requestedBy;
        this.approvedBy = requestedBy;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.postedAt = now;
        this.createdAt = now;
    }

    public void addLine(StockTransferLine line) {
        lines.add(line);
        line.setTransfer(this);
    }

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
    public java.util.List<StockTransferLine> getLines() { return lines; }
}
