package com.bebone.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "stock_balances")
public class StockBalance {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "quantity_on_hand", nullable = false, precision = 18, scale = 4)
    private BigDecimal quantityOnHand = BigDecimal.ZERO;
    @Version
    @Column(nullable = false)
    private Long version = 0L;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected StockBalance() {}

    public StockBalance(Long productId, Long warehouseId) {
        this(productId, warehouseId, null);
    }

    public StockBalance(Long productId, Long warehouseId, Long lotId) {
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.lotId = lotId;
        this.quantityOnHand = BigDecimal.ZERO;
        this.version = 0L;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getLotId() { return lotId; }
    public BigDecimal getQuantityOnHand() { return quantityOnHand; }
    public Long getVersion() { return version; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }

    public void credit(BigDecimal delta) {
        this.quantityOnHand = this.quantityOnHand.add(delta);
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }
}
