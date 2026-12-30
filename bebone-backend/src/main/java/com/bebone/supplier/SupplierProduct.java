package com.bebone.supplier;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "supplier_products")
public class SupplierProduct {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "supplier_product_code", length = 60)
    private String supplierProductCode;
    @Column(name = "lead_time_days")
    private Integer leadTimeDays;
    @Column(name = "preferred_flag", nullable = false)
    private boolean preferredFlag;
    @Column(length = 500)
    private String notes;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected SupplierProduct() {}

    public SupplierProduct(Long supplierId, Long productId, String supplierProductCode, Integer leadTimeDays,
                           boolean preferredFlag, String notes) {
        this.supplierId = supplierId;
        this.productId = productId;
        this.supplierProductCode = supplierProductCode;
        this.leadTimeDays = leadTimeDays;
        this.preferredFlag = preferredFlag;
        this.notes = notes;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }

    public void update(String supplierProductCode, Integer leadTimeDays, boolean preferredFlag, String notes) {
        this.supplierProductCode = supplierProductCode;
        this.leadTimeDays = leadTimeDays;
        this.preferredFlag = preferredFlag;
        this.notes = notes;
    }

    public Long getId() { return id; }
    public Long getSupplierId() { return supplierId; }
    public Long getProductId() { return productId; }
    public String getSupplierProductCode() { return supplierProductCode; }
    public Integer getLeadTimeDays() { return leadTimeDays; }
    public boolean isPreferredFlag() { return preferredFlag; }
    public String getNotes() { return notes; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
