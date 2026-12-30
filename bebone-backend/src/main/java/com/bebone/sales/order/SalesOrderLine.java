package com.bebone.sales.order;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "sales_order_lines")
public class SalesOrderLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false)
    private SalesOrder salesOrder;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "ordered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal orderedQuantity;
    @Column(name = "fulfilled_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal fulfilledQuantity = BigDecimal.ZERO;
    @Column(name = "unit_of_measure_id", nullable = false)
    private Long unitOfMeasureId;
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;
    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal discountAmount = BigDecimal.ZERO;
    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxAmount = BigDecimal.ZERO;
    @Column(name = "line_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal lineTotal = BigDecimal.ZERO;
    @Column(length = 500)
    private String notes;

    protected SalesOrderLine() {}
    public SalesOrderLine(Long productId, BigDecimal orderedQuantity, Long unitOfMeasureId,
                          BigDecimal unitPrice, BigDecimal discountAmount, String notes) {
        this.productId = productId; this.orderedQuantity = orderedQuantity; this.unitOfMeasureId = unitOfMeasureId;
        this.unitPrice = unitPrice; this.discountAmount = discountAmount == null ? BigDecimal.ZERO : discountAmount;
        this.notes = notes;
        recalculate(BigDecimal.ZERO);
    }
    void setSalesOrder(SalesOrder salesOrder) { this.salesOrder = salesOrder; }
    public void recalculate(BigDecimal taxRatePercent) {
        BigDecimal gross = orderedQuantity.multiply(unitPrice);
        BigDecimal taxable = gross.subtract(discountAmount);
        if (taxable.compareTo(BigDecimal.ZERO) < 0) taxable = BigDecimal.ZERO;
        this.taxAmount = taxable.multiply(taxRatePercent == null ? BigDecimal.ZERO : taxRatePercent)
                .divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
        this.lineTotal = taxable.add(this.taxAmount);
    }
    public BigDecimal grossAmount() { return orderedQuantity.multiply(unitPrice); }
    public BigDecimal outstandingQuantity() { return orderedQuantity.subtract(fulfilledQuantity); }
    public void fulfill(BigDecimal quantity) { this.fulfilledQuantity = this.fulfilledQuantity.add(quantity); }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getOrderedQuantity() { return orderedQuantity; }
    public BigDecimal getFulfilledQuantity() { return fulfilledQuantity; }
    public Long getUnitOfMeasureId() { return unitOfMeasureId; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public String getNotes() { return notes; }
}
