package com.bebone.catalog;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "products", uniqueConstraints = @UniqueConstraint(name = "uk_products_sku", columnNames = "sku"))
public class Product {
    public enum TrackingPolicy { NONE, BATCH, LOT, EXPIRY }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 50)
    private String sku;
    @Column(nullable = false, length = 180)
    private String name;
    @Column(length = 1000)
    private String description;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "base_uom_id", nullable = false)
    private UnitOfMeasure baseUom;
    @Column(nullable = false)
    private boolean active = true;
    @Enumerated(EnumType.STRING)
    @Column(name = "tracking_policy", nullable = false, length = 30)
    private TrackingPolicy trackingPolicy = TrackingPolicy.NONE;
    @Column(name = "low_stock_threshold", precision = 18, scale = 4)
    private BigDecimal lowStockThreshold;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Product() {}

    public Product(String sku, String name, String description, Category category, UnitOfMeasure baseUom,
                   TrackingPolicy trackingPolicy, BigDecimal lowStockThreshold) {
        this.sku = sku;
        this.name = name;
        this.description = description;
        this.category = category;
        this.baseUom = baseUom;
        this.trackingPolicy = trackingPolicy == null ? TrackingPolicy.NONE : trackingPolicy;
        this.lowStockThreshold = lowStockThreshold;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC); }

    public void update(String name, String description, Category category, UnitOfMeasure baseUom,
                       TrackingPolicy trackingPolicy, BigDecimal lowStockThreshold) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.baseUom = baseUom;
        this.trackingPolicy = trackingPolicy == null ? TrackingPolicy.NONE : trackingPolicy;
        this.lowStockThreshold = lowStockThreshold;
    }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public Long getCategoryId() { return category.getId(); }
    public Long getBaseUomId() { return baseUom.getId(); }
    public boolean isActive() { return active; }
    public TrackingPolicy getTrackingPolicy() { return trackingPolicy; }
    public BigDecimal getLowStockThreshold() { return lowStockThreshold; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }

    public void setActive(boolean active) { this.active = active; }
}
