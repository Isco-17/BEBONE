package com.bebone.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "warehouse_stock_thresholds", uniqueConstraints = @UniqueConstraint(
        name = "uk_warehouse_stock_thresholds", columnNames = {"warehouse_id", "product_id"}))
public class WarehouseStockThreshold {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "low_stock_threshold", nullable = false, precision = 18, scale = 4)
    private BigDecimal lowStockThreshold;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected WarehouseStockThreshold() {}

    public WarehouseStockThreshold(Long warehouseId, Long productId, BigDecimal lowStockThreshold) {
        this.warehouseId = warehouseId;
        this.productId = productId;
        this.lowStockThreshold = lowStockThreshold;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public void update(BigDecimal lowStockThreshold) {
        this.lowStockThreshold = lowStockThreshold;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getProductId() { return productId; }
    public BigDecimal getLowStockThreshold() { return lowStockThreshold; }
}
