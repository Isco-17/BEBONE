package com.bebone.locations;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "warehouses")
public class Warehouse {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "location_id", nullable = false)
    private Long locationId;
    @Column(nullable = false, unique = true, length = 40)
    private String code;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false)
    private boolean active = true;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Warehouse() {}

    public Warehouse(Long locationId, String code, String name) {
        this.locationId = locationId;
        this.code = code;
        this.name = name;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC); }

    public Long getId() { return id; }
    public Long getLocationId() { return locationId; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public boolean isActive() { return active; }

    public void update(String name) { this.name = name; }
    public void setActive(boolean active) { this.active = active; }
}
