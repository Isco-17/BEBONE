package com.bebone.locations;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "locations")
public class Location {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 40)
    private String code;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false, length = 40)
    private String type;
    @Column(name = "parent_location_id")
    private Long parentLocationId;
    @Column(nullable = false)
    private boolean active = true;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Location() {}

    public Location(String code, String name, String type, Long parentLocationId) {
        this.code = code;
        this.name = name;
        this.type = type;
        this.parentLocationId = parentLocationId;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC); }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getType() { return type; }
    public Long getParentLocationId() { return parentLocationId; }
    public boolean isActive() { return active; }

    public void update(String name, String type, Long parentLocationId) {
        this.name = name;
        this.type = type;
        this.parentLocationId = parentLocationId;
    }

    public void setActive(boolean active) { this.active = active; }
}
