package com.bebone.procurement.requisition;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "purchase_requisition_lines")
public class PurchaseRequisitionLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requisition_id", nullable = false)
    private PurchaseRequisition requisition;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "requested_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal requestedQuantity;
    @Column(name = "base_uom_id", nullable = false)
    private Long baseUomId;
    @Column(length = 500)
    private String notes;

    protected PurchaseRequisitionLine() {}
    public PurchaseRequisitionLine(Long productId, BigDecimal requestedQuantity, Long baseUomId, String notes) {
        this.productId = productId; this.requestedQuantity = requestedQuantity; this.baseUomId = baseUomId; this.notes = notes;
    }
    void setRequisition(PurchaseRequisition requisition) { this.requisition = requisition; }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getRequestedQuantity() { return requestedQuantity; }
    public Long getBaseUomId() { return baseUomId; }
    public String getNotes() { return notes; }
}
