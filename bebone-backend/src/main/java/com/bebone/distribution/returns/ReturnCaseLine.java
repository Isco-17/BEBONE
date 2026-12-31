package com.bebone.distribution.returns;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "return_case_lines")
public class ReturnCaseLine {
    public enum Disposition { RESTOCK, QUARANTINE, REJECT, DISPOSE, OTHER }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_case_id", nullable = false)
    private ReturnCase returnCase;
    @Column(name = "sales_order_line_id")
    private Long salesOrderLineId;
    @Column(name = "consignment_line_id")
    private Long consignmentLineId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "unit_of_measure_id", nullable = false)
    private Long unitOfMeasureId;
    @Column(name = "requested_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal requestedQuantity;
    @Column(name = "received_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;
    @Column(name = "inspected_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal inspectedQuantity = BigDecimal.ZERO;
    @Column(name = "approved_restock_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal approvedRestockQuantity = BigDecimal.ZERO;
    @Column(name = "posted_restock_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal postedRestockQuantity = BigDecimal.ZERO;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Disposition disposition;
    @Column(name = "condition_notes", length = 1000)
    private String conditionNotes;
    @Column(name = "inventory_movement_id")
    private Long inventoryMovementId;

    protected ReturnCaseLine() {}

    public ReturnCaseLine(Long salesOrderLineId, Long consignmentLineId, Long productId, Long unitOfMeasureId,
                          BigDecimal requestedQuantity) {
        this.salesOrderLineId = salesOrderLineId;
        this.consignmentLineId = consignmentLineId;
        this.productId = productId;
        this.unitOfMeasureId = unitOfMeasureId;
        this.requestedQuantity = requestedQuantity;
    }

    void setReturnCase(ReturnCase returnCase) { this.returnCase = returnCase; }
    public void receive(BigDecimal quantity) { this.receivedQuantity = this.receivedQuantity.add(quantity); }
    public void inspect(BigDecimal inspectedQty, Disposition disposition, BigDecimal approvedRestockQty, String notes) {
        this.inspectedQuantity = this.inspectedQuantity.add(inspectedQty);
        this.disposition = disposition;
        this.approvedRestockQuantity = this.approvedRestockQuantity.add(approvedRestockQty);
        this.conditionNotes = notes;
    }
    public void markPosted(Long movementId, BigDecimal qty) {
        this.inventoryMovementId = movementId;
        this.postedRestockQuantity = this.postedRestockQuantity.add(qty);
    }

    public Long getId() { return id; }
    public Long getSalesOrderLineId() { return salesOrderLineId; }
    public Long getConsignmentLineId() { return consignmentLineId; }
    public Long getProductId() { return productId; }
    public Long getUnitOfMeasureId() { return unitOfMeasureId; }
    public BigDecimal getRequestedQuantity() { return requestedQuantity; }
    public BigDecimal getReceivedQuantity() { return receivedQuantity; }
    public BigDecimal getInspectedQuantity() { return inspectedQuantity; }
    public BigDecimal getApprovedRestockQuantity() { return approvedRestockQuantity; }
    public BigDecimal getPostedRestockQuantity() { return postedRestockQuantity; }
    public Disposition getDisposition() { return disposition; }
    public String getConditionNotes() { return conditionNotes; }
    public Long getInventoryMovementId() { return inventoryMovementId; }
}
