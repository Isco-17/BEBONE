package com.bebone.locations;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "user_warehouse_access", uniqueConstraints = @UniqueConstraint(
        name = "uk_user_warehouse_access", columnNames = {"user_id", "warehouse_id"}))
public class WarehouseAccess {
    public enum AccessLevel { VIEW, OPERATE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private com.bebone.users.User user;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Enumerated(EnumType.STRING)
    @Column(name = "access_level", nullable = false, length = 20)
    private AccessLevel accessLevel;
    @Column(nullable = false)
    private boolean active = true;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected WarehouseAccess() {}

    public WarehouseAccess(Long userId, Long warehouseId, AccessLevel accessLevel) {
        this.userId = userId;
        this.warehouseId = warehouseId;
        this.accessLevel = accessLevel;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC); }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getUsername() { return user == null ? null : user.getUsername(); }
    public Long getWarehouseId() { return warehouseId; }
    public AccessLevel getAccessLevel() { return accessLevel; }
    public boolean isActive() { return active; }
    public void update(AccessLevel accessLevel, boolean active) {
        this.accessLevel = accessLevel;
        this.active = active;
    }
}
