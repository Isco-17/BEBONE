package com.bebone.procurement.goodsreceipt;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "goods_receipt_lines")
public class GoodsReceiptLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "goods_receipt_id", nullable = false)
    private GoodsReceipt goodsReceipt;
    @Column(name = "purchase_order_line_id", nullable = false)
    private Long purchaseOrderLineId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "delivered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal deliveredQuantity;
    @Column(name = "accepted_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal acceptedQuantity;
    @Column(name = "rejected_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal rejectedQuantity;
    @Column(name = "uom_id")
    private Long uomId;
    @Column(name = "base_quantity", precision = 18, scale = 4)
    private BigDecimal baseQuantity;
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;
    @Column(name = "inventory_movement_id")
    private Long inventoryMovementId;
    @Column(name = "reversal_movement_id")
    private Long reversalMovementId;
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "lot_number", length = 80)
    private String lotNumber;
    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    protected GoodsReceiptLine() {}
    public GoodsReceiptLine(Long purchaseOrderLineId, Long productId, BigDecimal deliveredQuantity,
                            BigDecimal acceptedQuantity, BigDecimal rejectedQuantity, Long uomId,
                            BigDecimal baseQuantity, String rejectionReason) {
        this(purchaseOrderLineId, productId, deliveredQuantity, acceptedQuantity, rejectedQuantity,
                uomId, baseQuantity, rejectionReason, null, null);
    }
    public GoodsReceiptLine(Long purchaseOrderLineId, Long productId, BigDecimal deliveredQuantity,
                            BigDecimal acceptedQuantity, BigDecimal rejectedQuantity, Long uomId,
                            BigDecimal baseQuantity, String rejectionReason, String lotNumber,
                            LocalDate expiryDate) {
        this.purchaseOrderLineId = purchaseOrderLineId; this.productId = productId;
        this.deliveredQuantity = deliveredQuantity; this.acceptedQuantity = acceptedQuantity;
        this.rejectedQuantity = rejectedQuantity; this.uomId = uomId; this.baseQuantity = baseQuantity;
        this.rejectionReason = rejectionReason;
        this.lotNumber = lotNumber; this.expiryDate = expiryDate;
    }
    void setGoodsReceipt(GoodsReceipt goodsReceipt) { this.goodsReceipt = goodsReceipt; }
    public void setInventoryMovementId(Long inventoryMovementId) { this.inventoryMovementId = inventoryMovementId; }
    public void setReversalMovementId(Long reversalMovementId) { this.reversalMovementId = reversalMovementId; }
    public void setBaseQuantity(BigDecimal baseQuantity) { this.baseQuantity = baseQuantity; }
    public void setLotId(Long lotId) { this.lotId = lotId; }
    public Long getId() { return id; }
    public Long getPurchaseOrderLineId() { return purchaseOrderLineId; }
    public Long getProductId() { return productId; }
    public BigDecimal getDeliveredQuantity() { return deliveredQuantity; }
    public BigDecimal getAcceptedQuantity() { return acceptedQuantity; }
    public BigDecimal getRejectedQuantity() { return rejectedQuantity; }
    public Long getUomId() { return uomId; }
    public BigDecimal getBaseQuantity() { return baseQuantity; }
    public String getRejectionReason() { return rejectionReason; }
    public Long getInventoryMovementId() { return inventoryMovementId; }
    public Long getReversalMovementId() { return reversalMovementId; }
    public Long getLotId() { return lotId; }
    public String getLotNumber() { return lotNumber; }
    public LocalDate getExpiryDate() { return expiryDate; }
}
