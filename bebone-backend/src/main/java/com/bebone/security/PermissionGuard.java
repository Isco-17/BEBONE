package com.bebone.security;

import com.bebone.locations.WarehouseRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import java.util.Optional;

@Component("permissions")
public class PermissionGuard {
    private final WarehouseRepository warehouses;

    public PermissionGuard(WarehouseRepository warehouses) { this.warehouses = warehouses; }

    public boolean has(String permission) {
        return principal().map(p -> p.permissions().contains(permission)).orElse(false);
    }

    public boolean canAccessLocation(Long locationId) {
        if (locationId == null) return false;
        return principal().map(p -> p.globalScope() || p.locationScopes().contains(locationId)).orElse(false);
    }

    public boolean canAccessWarehouse(Long warehouseId) {
        if (warehouseId == null) return false;
        Optional<BeboneUserDetails> principal = principal();
        if (principal.isEmpty()) return false;
        if (principal.get().globalScope()) return true;
        return warehouses.findById(warehouseId)
                .map(w -> principal.get().locationScopes().contains(w.getLocationId()))
                .orElse(false);
    }

    private Optional<BeboneUserDetails> principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof BeboneUserDetails details)) return Optional.empty();
        return Optional.of(details);
    }
}
