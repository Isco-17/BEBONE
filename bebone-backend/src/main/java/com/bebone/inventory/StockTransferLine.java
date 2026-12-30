package com.bebone.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "stock_transfer_lines", uniqueConstraints = @UniqueConstraint(
        name = "uk_stock_transfer_lines_transfer_product", columnNames = {"transfer_id", "product_id"}))
public class StockTransferLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_id", nullable = false)
    private StockTransfer transfer;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;
    @Column(name = "base_uom_id", nullable = false)
    private Long baseUomId;

    protected StockTransferLine() {}

    public StockTransferLine(Long productId, BigDecimal quantity, Long baseUomId) {
        this.productId = productId;
        this.quantity = quantity;
        this.baseUomId = baseUomId;
    }

    void setTransfer(StockTransfer transfer) { this.transfer = transfer; }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getQuantity() { return quantity; }
    public Long getBaseUomId() { return baseUomId; }
}
