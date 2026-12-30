package com.bebone.procurement.purchaseorder;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "purchase_order_lines")
public class PurchaseOrderLine {
    public enum LineStatus { OPEN, PARTIALLY_RECEIVED, RECEIVED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "ordered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal orderedQuantity;
    @Column(name = "received_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;
    @Column(name = "base_uom_id", nullable = false)
    private Long baseUomId;
    @Column(name = "line_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal lineTotal;
    @Enumerated(EnumType.STRING)
    @Column(name = "line_status", nullable = false, length = 30)
    private LineStatus lineStatus = LineStatus.OPEN;
    @Column(length = 500)
    private String notes;

    protected PurchaseOrderLine() {}
    public PurchaseOrderLine(Long productId, BigDecimal orderedQuantity, BigDecimal unitPrice, Long baseUomId, String notes) {
        this.productId = productId; this.orderedQuantity = orderedQuantity; this.unitPrice = unitPrice;
        this.baseUomId = baseUomId; this.notes = notes; this.lineTotal = orderedQuantity.multiply(unitPrice);
    }
    void setPurchaseOrder(PurchaseOrder purchaseOrder) { this.purchaseOrder = purchaseOrder; }
    public void addReceived(BigDecimal qty) { this.receivedQuantity = this.receivedQuantity.add(qty); refreshLineStatus(); }
    public void subtractReceived(BigDecimal qty) {
        this.receivedQuantity = this.receivedQuantity.subtract(qty).max(BigDecimal.ZERO);
        refreshLineStatus();
    }
    public void amend(BigDecimal orderedQuantity, BigDecimal unitPrice, Long baseUomId, String notes) {
        this.orderedQuantity = orderedQuantity; this.unitPrice = unitPrice; this.baseUomId = baseUomId;
        this.notes = notes; this.lineTotal = orderedQuantity.multiply(unitPrice);
        refreshLineStatus();
    }
    public void markCancelled() { this.lineStatus = LineStatus.CANCELLED; }
    public void refreshLineStatus() {
        if (this.lineStatus == LineStatus.CANCELLED) return;
        if (receivedQuantity.compareTo(BigDecimal.ZERO) <= 0) this.lineStatus = LineStatus.OPEN;
        else if (outstandingQuantity().compareTo(BigDecimal.ZERO) <= 0) this.lineStatus = LineStatus.RECEIVED;
        else this.lineStatus = LineStatus.PARTIALLY_RECEIVED;
    }
    public BigDecimal outstandingQuantity() { return orderedQuantity.subtract(receivedQuantity); }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getOrderedQuantity() { return orderedQuantity; }
    public BigDecimal getReceivedQuantity() { return receivedQuantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public Long getBaseUomId() { return baseUomId; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public LineStatus getLineStatus() { return lineStatus; }
    public String getNotes() { return notes; }
}
