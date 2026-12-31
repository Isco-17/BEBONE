package com.bebone.catalog;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "units_of_measure")
public class UnitOfMeasure {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 20)
    private String code;
    @Column(nullable = false, length = 80)
    private String name;
    @Column(length = 40)
    private String dimension;
    @Column(name = "conversion_factor_to_base", nullable = false, precision = 18, scale = 6)
    private BigDecimal conversionFactorToBase = BigDecimal.ONE;
    @Column(nullable = false)
    private boolean active = true;

    protected UnitOfMeasure() {}

    public UnitOfMeasure(String code, String name, String dimension) {
        this(code, name, dimension, BigDecimal.ONE);
    }

    public UnitOfMeasure(String code, String name, String dimension, BigDecimal conversionFactorToBase) {
        this.code = code;
        this.name = name;
        this.dimension = dimension;
        this.conversionFactorToBase = conversionFactorToBase == null ? BigDecimal.ONE : conversionFactorToBase;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getDimension() { return dimension; }
    public BigDecimal getConversionFactorToBase() { return conversionFactorToBase; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public void update(String name, String dimension) {
        this.name = name;
        this.dimension = dimension;
    }

    public void update(String name, String dimension, BigDecimal conversionFactorToBase) {
        this.name = name;
        this.dimension = dimension;
        if (conversionFactorToBase != null) this.conversionFactorToBase = conversionFactorToBase;
    }
}
