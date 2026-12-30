package com.bebone.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "stock_count_lines")
public class StockCountLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_count_id", nullable = false)
    private StockCount count;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "expected_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal expectedQuantity;
    @Column(name = "counted_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal countedQuantity;
    @Column(name = "variance_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal varianceQuantity;
    @Column(name = "posted_movement_id")
    private Long postedMovementId;
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "variance_reason", length = 500)
    private String varianceReason;

    protected StockCountLine() {}

    public StockCountLine(Long productId, BigDecimal expectedQuantity, BigDecimal countedQuantity) {
        this(productId, expectedQuantity, countedQuantity, null, null);
    }

    public StockCountLine(Long productId, BigDecimal expectedQuantity, BigDecimal countedQuantity,
                          Long lotId, String varianceReason) {
        this.productId = productId;
        this.expectedQuantity = expectedQuantity;
        this.countedQuantity = countedQuantity;
        this.lotId = lotId;
        this.varianceReason = varianceReason;
        this.varianceQuantity = countedQuantity.subtract(expectedQuantity);
    }

    void setCount(StockCount count) { this.count = count; }
    public void setPostedMovementId(Long postedMovementId) { this.postedMovementId = postedMovementId; }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getExpectedQuantity() { return expectedQuantity; }
    public BigDecimal getCountedQuantity() { return countedQuantity; }
    public BigDecimal getVarianceQuantity() { return varianceQuantity; }
    public Long getPostedMovementId() { return postedMovementId; }
    public Long getLotId() { return lotId; }
    public String getVarianceReason() { return varianceReason; }
}
