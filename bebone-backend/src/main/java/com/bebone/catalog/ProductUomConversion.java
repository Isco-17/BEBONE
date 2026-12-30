package com.bebone.catalog;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "product_uom_conversions")
public class ProductUomConversion {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "from_uom_id", nullable = false)
    private Long fromUomId;
    @Column(name = "to_uom_id", nullable = false)
    private Long toUomId;
    @Column(nullable = false, precision = 18, scale = 6)
    private BigDecimal factor;
    @Column(name = "effective_from", nullable = false)
    private OffsetDateTime effectiveFrom;
    @Column(nullable = false)
    private boolean active = true;

    protected ProductUomConversion() {}

    public ProductUomConversion(Long productId, Long fromUomId, Long toUomId,
                                BigDecimal factor, OffsetDateTime effectiveFrom) {
        this.productId = productId;
        this.fromUomId = fromUomId;
        this.toUomId = toUomId;
        this.factor = factor;
        this.effectiveFrom = effectiveFrom == null ? OffsetDateTime.now(java.time.ZoneOffset.UTC) : effectiveFrom;
        this.active = true;
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getFromUomId() { return fromUomId; }
    public Long getToUomId() { return toUomId; }
    public BigDecimal getFactor() { return factor; }
    public OffsetDateTime getEffectiveFrom() { return effectiveFrom; }
    public boolean isActive() { return active; }

    public void deactivate() { this.active = false; }
}
