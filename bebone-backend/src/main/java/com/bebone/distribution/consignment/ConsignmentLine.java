package com.bebone.distribution.consignment;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "consignment_lines")
public class ConsignmentLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consignment_id", nullable = false)
    private Consignment consignment;
    @Column(name = "fulfilment_task_line_id")
    private Long fulfilmentTaskLineId;
    @Column(name = "sales_order_line_id", nullable = false)
    private Long salesOrderLineId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "unit_of_measure_id", nullable = false)
    private Long unitOfMeasureId;
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;
    @Column(name = "dispatched_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal dispatchedQuantity = BigDecimal.ZERO;
    @Column(name = "delivered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal deliveredQuantity = BigDecimal.ZERO;
    @Column(length = 500)
    private String notes;

    protected ConsignmentLine() {}

    public ConsignmentLine(Long fulfilmentTaskLineId, Long salesOrderLineId, Long productId,
                           Long unitOfMeasureId, BigDecimal quantity, String notes) {
        this.fulfilmentTaskLineId = fulfilmentTaskLineId;
        this.salesOrderLineId = salesOrderLineId;
        this.productId = productId;
        this.unitOfMeasureId = unitOfMeasureId;
        this.quantity = quantity;
        this.notes = notes;
    }

    void setConsignment(Consignment consignment) { this.consignment = consignment; }
    public void markDispatched() { this.dispatchedQuantity = this.quantity; }
    public void addDelivered(BigDecimal qty) { this.deliveredQuantity = this.deliveredQuantity.add(qty); }
    public BigDecimal outstandingDelivery() { return dispatchedQuantity.subtract(deliveredQuantity); }

    public Long getId() { return id; }
    public Consignment getConsignment() { return consignment; }
    public Long getFulfilmentTaskLineId() { return fulfilmentTaskLineId; }
    public Long getSalesOrderLineId() { return salesOrderLineId; }
    public Long getProductId() { return productId; }
    public Long getUnitOfMeasureId() { return unitOfMeasureId; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getDispatchedQuantity() { return dispatchedQuantity; }
    public BigDecimal getDeliveredQuantity() { return deliveredQuantity; }
    public String getNotes() { return notes; }
}
