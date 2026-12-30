package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "inventory_lots", uniqueConstraints = @UniqueConstraint(
        name = "uk_inventory_lots_product_warehouse_lot",
        columnNames = {"product_id", "warehouse_id", "lot_number"}))
public class InventoryLot {
    public enum Status { ACTIVE, QUARANTINED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "lot_number", nullable = false, length = 80)
    private String lotNumber;
    @Column(name = "expiry_date")
    private LocalDate expiryDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.ACTIVE;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected InventoryLot() {}

    public InventoryLot(Long productId, Long warehouseId, String lotNumber, LocalDate expiryDate) {
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.lotNumber = lotNumber;
        this.expiryDate = expiryDate;
        this.status = Status.ACTIVE;
        this.createdAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public String getLotNumber() { return lotNumber; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public Status getStatus() { return status; }
    public OffsetDateTime getCreatedAt() { return createdAt; }

    public void quarantine() { this.status = Status.QUARANTINED; }
    public void activate() { this.status = Status.ACTIVE; }
}
