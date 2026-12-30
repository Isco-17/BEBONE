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
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "uom_id")
    private Long uomId;
    @Column(name = "source_quantity", precision = 18, scale = 4)
    private BigDecimal sourceQuantity;

    protected StockTransferLine() {}

    public StockTransferLine(Long productId, BigDecimal quantity, Long baseUomId) {
        this(productId, quantity, baseUomId, null, null, null);
    }

    public StockTransferLine(Long productId, BigDecimal quantity, Long baseUomId, Long lotId,
                             Long uomId, BigDecimal sourceQuantity) {
        this.productId = productId;
        this.quantity = quantity;
        this.baseUomId = baseUomId;
        this.lotId = lotId;
        this.uomId = uomId;
        this.sourceQuantity = sourceQuantity;
    }

    void setTransfer(StockTransfer transfer) { this.transfer = transfer; }
    public void setLotId(Long lotId) { this.lotId = lotId; }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getQuantity() { return quantity; }
    public Long getBaseUomId() { return baseUomId; }
    public Long getLotId() { return lotId; }
    public Long getUomId() { return uomId; }
    public BigDecimal getSourceQuantity() { return sourceQuantity; }
}
