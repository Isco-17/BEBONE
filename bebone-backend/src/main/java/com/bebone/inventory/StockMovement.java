package com.bebone.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "stock_movements")
public class StockMovement {
    public enum Type {
        RECEIPT, ISSUE, TRANSFER_OUT, TRANSFER_IN, RETURN,
        ADJUSTMENT, COUNT_VARIANCE, REVERSAL, OPENING_BALANCE
    }

    public enum Status { POSTED, QUARANTINED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 80)
    private String reference;
    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 40)
    private Type movementType;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "quantity_delta", nullable = false, precision = 18, scale = 4)
    private BigDecimal quantityDelta;
    @Column(name = "base_uom_id", nullable = false)
    private Long baseUomId;
    @Column(name = "source_reference", length = 120)
    private String sourceReference;
    @Column(length = 500)
    private String reason;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "reversal_of_id")
    private Long reversalOfId;
    @Column(name = "transfer_id")
    private Long transferId;
    @Column(name = "storage_location_id")
    private Long storageLocationId;
    @Column(length = 30)
    private String disposition;
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "source_uom_id")
    private Long sourceUomId;
    @Column(name = "source_quantity", precision = 18, scale = 4)
    private BigDecimal sourceQuantity;

    protected StockMovement() {}

    public StockMovement(String reference, Type movementType, Long productId, Long warehouseId,
                         BigDecimal quantityDelta, Long baseUomId, String sourceReference, String reason,
                         Status status, Long createdBy, Long reversalOfId, Long transferId,
                         Long storageLocationId, String disposition) {
        this(reference, movementType, productId, warehouseId, quantityDelta, baseUomId,
                sourceReference, reason, status, createdBy, reversalOfId, transferId,
                storageLocationId, disposition, null, null, null);
    }

    public StockMovement(String reference, Type movementType, Long productId, Long warehouseId,
                         BigDecimal quantityDelta, Long baseUomId, String sourceReference, String reason,
                         Status status, Long createdBy, Long reversalOfId, Long transferId,
                         Long storageLocationId, String disposition, Long lotId,
                         Long sourceUomId, BigDecimal sourceQuantity) {
        this.reference = reference;
        this.movementType = movementType;
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.quantityDelta = quantityDelta;
        this.baseUomId = baseUomId;
        this.sourceReference = sourceReference;
        this.reason = reason;
        this.status = status;
        this.createdBy = createdBy;
        this.createdAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.reversalOfId = reversalOfId;
        this.transferId = transferId;
        this.storageLocationId = storageLocationId;
        this.disposition = disposition;
        this.lotId = lotId;
        this.sourceUomId = sourceUomId;
        this.sourceQuantity = sourceQuantity;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Type getMovementType() { return movementType; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public BigDecimal getQuantityDelta() { return quantityDelta; }
    public Long getBaseUomId() { return baseUomId; }
    public String getSourceReference() { return sourceReference; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public Long getReversalOfId() { return reversalOfId; }
    public Long getTransferId() { return transferId; }
    public Long getStorageLocationId() { return storageLocationId; }
    public String getDisposition() { return disposition; }
    public Long getLotId() { return lotId; }
    public Long getSourceUomId() { return sourceUomId; }
    public BigDecimal getSourceQuantity() { return sourceQuantity; }
}
