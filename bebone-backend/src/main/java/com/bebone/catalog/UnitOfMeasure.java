package com.bebone.catalog;

import jakarta.persistence.*;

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

    protected UnitOfMeasure() {}

    public UnitOfMeasure(String code, String name, String dimension) {
        this.code = code;
        this.name = name;
        this.dimension = dimension;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getDimension() { return dimension; }

    public void update(String name, String dimension) {
        this.name = name;
        this.dimension = dimension;
    }
}
