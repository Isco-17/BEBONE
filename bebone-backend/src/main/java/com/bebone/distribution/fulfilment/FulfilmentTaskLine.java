package com.bebone.distribution.fulfilment;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "fulfilment_task_lines")
public class FulfilmentTaskLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fulfilment_task_id", nullable = false)
    private FulfilmentTask task;
    @Column(name = "sales_order_line_id", nullable = false)
    private Long salesOrderLineId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "unit_of_measure_id", nullable = false)
    private Long unitOfMeasureId;
    @Column(name = "requested_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal requestedQuantity;
    @Column(name = "picked_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal pickedQuantity = BigDecimal.ZERO;
    @Column(name = "packed_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal packedQuantity = BigDecimal.ZERO;
    @Column(name = "dispatched_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal dispatchedQuantity = BigDecimal.ZERO;
    @Column(name = "shortage_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal shortageQuantity = BigDecimal.ZERO;
    @Column(length = 500)
    private String notes;

    protected FulfilmentTaskLine() {}

    public FulfilmentTaskLine(Long salesOrderLineId, Long productId, Long unitOfMeasureId, BigDecimal requestedQuantity) {
        this.salesOrderLineId = salesOrderLineId;
        this.productId = productId;
        this.unitOfMeasureId = unitOfMeasureId;
        this.requestedQuantity = requestedQuantity;
    }

    void setTask(FulfilmentTask task) { this.task = task; }

    public BigDecimal remainingToPick() { return requestedQuantity.subtract(pickedQuantity).subtract(shortageQuantity); }
    public BigDecimal remainingToPack() { return pickedQuantity.subtract(packedQuantity); }
    public BigDecimal remainingToDispatch() { return packedQuantity.subtract(dispatchedQuantity); }

    public void pick(BigDecimal picked, BigDecimal shortage, String notes) {
        this.pickedQuantity = this.pickedQuantity.add(picked);
        this.shortageQuantity = this.shortageQuantity.add(shortage);
        if (notes != null && !notes.isBlank()) this.notes = notes.trim();
    }
    public void pack(BigDecimal packed) { this.packedQuantity = this.packedQuantity.add(packed); }
    public void dispatch(BigDecimal qty) { this.dispatchedQuantity = this.dispatchedQuantity.add(qty); }

    public Long getId() { return id; }
    public FulfilmentTask getTask() { return task; }
    public Long getSalesOrderLineId() { return salesOrderLineId; }
    public Long getProductId() { return productId; }
    public Long getUnitOfMeasureId() { return unitOfMeasureId; }
    public BigDecimal getRequestedQuantity() { return requestedQuantity; }
    public BigDecimal getPickedQuantity() { return pickedQuantity; }
    public BigDecimal getPackedQuantity() { return packedQuantity; }
    public BigDecimal getDispatchedQuantity() { return dispatchedQuantity; }
    public BigDecimal getShortageQuantity() { return shortageQuantity; }
    public String getNotes() { return notes; }
}
