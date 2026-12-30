package com.bebone.sales.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "product_prices")
public class ProductPrice {
    public enum Status { ACTIVE, INACTIVE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "price_list_id", nullable = false)
    private Long priceListId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;
    @Column(name = "valid_from")
    private LocalDate validFrom;
    @Column(name = "valid_to")
    private LocalDate validTo;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.ACTIVE;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected ProductPrice() {}
    public ProductPrice(Long priceListId, Long productId, BigDecimal unitPrice, LocalDate validFrom, LocalDate validTo) {
        this.priceListId = priceListId; this.productId = productId; this.unitPrice = unitPrice;
        this.validFrom = validFrom; this.validTo = validTo;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void update(BigDecimal unitPrice, LocalDate validFrom, LocalDate validTo, Status status) {
        this.unitPrice = unitPrice; this.validFrom = validFrom; this.validTo = validTo; this.status = status;
    }
    public Long getId() { return id; }
    public Long getPriceListId() { return priceListId; }
    public Long getProductId() { return productId; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Status getStatus() { return status; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
