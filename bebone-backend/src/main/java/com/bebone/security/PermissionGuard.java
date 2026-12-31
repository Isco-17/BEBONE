package com.bebone.security;

import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseAccess;
import com.bebone.locations.WarehouseAccessRepository;
import com.bebone.locations.WarehouseRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component("permissions")
public class PermissionGuard {
    private final WarehouseRepository warehouses;
    private final WarehouseAccessRepository warehouseAccess;

    public PermissionGuard(WarehouseRepository warehouses, WarehouseAccessRepository warehouseAccess) {
        this.warehouses = warehouses;
        this.warehouseAccess = warehouseAccess;
    }

    public boolean has(String permission) {
        return principal().map(p -> p.permissions().contains(permission)).orElse(false);
    }

    public boolean hasGlobalScope() {
        return principal().map(BeboneUserDetails::globalScope).orElse(false);
    }

    public boolean canAccessLocation(Long locationId) {
        if (locationId == null) return false;
        return principal().map(p -> p.globalScope() || p.locationScopes().contains(locationId)).orElse(false);
    }

    public boolean canAccessWarehouse(Long warehouseId) {
        return hasWarehouseLevel(warehouseId, WarehouseAccess.AccessLevel.VIEW);
    }

    public boolean canOperateWarehouse(Long warehouseId) {
        return hasWarehouseLevel(warehouseId, WarehouseAccess.AccessLevel.OPERATE);
    }

    public List<Long> accessibleWarehouseIds() {
        Optional<BeboneUserDetails> principal = principal();
        if (principal.isEmpty()) return List.of();
        BeboneUserDetails user = principal.get();
        if (user.globalScope()) return warehouses.findAll().stream().map(Warehouse::getId).toList();
        if (warehouseAccess.existsByUserId(user.userId())) {
            return warehouseAccess.findByUserIdAndActiveTrue(user.userId()).stream()
                    .map(WarehouseAccess::getWarehouseId).toList();
        }
        if (user.locationScopes().isEmpty()) return List.of();
        return warehouses.findAll().stream()
                .filter(w -> user.locationScopes().contains(w.getLocationId()))
                .map(Warehouse::getId).toList();
    }

    private boolean hasWarehouseLevel(Long warehouseId, WarehouseAccess.AccessLevel level) {
        if (warehouseId == null) return false;
        Optional<BeboneUserDetails> principal = principal();
        if (principal.isEmpty()) return false;
        BeboneUserDetails user = principal.get();
        if (user.globalScope()) return true;
        Optional<Warehouse> warehouse = warehouses.findById(warehouseId);
        if (warehouse.isEmpty()) return false;
        if (warehouseAccess.existsByUserId(user.userId())) {
            return warehouseAccess.findByUserIdAndActiveTrue(user.userId()).stream()
                    .anyMatch(a -> a.getWarehouseId().equals(warehouseId)
                            && (a.getAccessLevel() == WarehouseAccess.AccessLevel.OPERATE
                                || level == WarehouseAccess.AccessLevel.VIEW));
        }
        return user.locationScopes().contains(warehouse.get().getLocationId());
    }

    private Optional<BeboneUserDetails> principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof BeboneUserDetails details)) return Optional.empty();
        return Optional.of(details);
    }
}
