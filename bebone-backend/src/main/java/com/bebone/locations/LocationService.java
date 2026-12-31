package com.bebone.locations;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class LocationService {
    private final LocationRepository locations;
    private final WarehouseRepository warehouses;
    private final PermissionGuard permissions;
    private final AuditService auditService;

    public LocationService(LocationRepository locations, WarehouseRepository warehouses,
                           PermissionGuard permissions, AuditService auditService) {
        this.locations = locations;
        this.warehouses = warehouses;
        this.permissions = permissions;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('location:read')")
    @Transactional(readOnly = true)
    public PageResponse<LocationDtos.LocationResponse> list(Boolean active, Pageable pageable) {
        List<Location> allowed = permittedLocations();
        if (active != null) allowed = allowed.stream().filter(l -> l.isActive() == active).toList();
        return page(allowed.stream().sorted(Comparator.comparing(Location::getCode)).toList(),
                pageable, LocationDtos.LocationResponse::from);
    }

    @PreAuthorize("@permissions.has('location:read') and @permissions.canAccessLocation(#id)")
    @Transactional(readOnly = true)
    public LocationDtos.LocationResponse get(Long id) {
        return LocationDtos.LocationResponse.from(requireLocation(id));
    }

    @PreAuthorize("@permissions.has('location:manage')")
    public LocationDtos.LocationResponse create(LocationDtos.CreateLocationRequest request) {
        String code = request.code().trim().toUpperCase();
        if (locations.existsByCodeIgnoreCase(code)) throw new ConflictException("Location code already exists");
        if (request.parentLocationId() != null) {
            requireLocation(request.parentLocationId());
            requireLocationAccess(request.parentLocationId());
        }
        Location saved = locations.save(new Location(code, request.name().trim(),
                request.type().trim(), request.parentLocationId()));
        auditService.record("LOCATION_CREATED", "LOCATION", String.valueOf(saved.getId()),
                "Location created", Map.of("code", code));
        return LocationDtos.LocationResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessLocation(#id)")
    public LocationDtos.LocationResponse update(Long id, LocationDtos.UpdateLocationRequest request) {
        Location location = requireLocation(id);
        if (request.parentLocationId() != null) {
            if (request.parentLocationId().equals(id)) {
                throw new IllegalArgumentException("Location cannot be its own parent");
            }
            requireLocation(request.parentLocationId());
            requireLocationAccess(request.parentLocationId());
            assertNoLocationCycle(id, request.parentLocationId());
        }
        location.update(request.name().trim(), request.type().trim(), request.parentLocationId());
        auditService.record("LOCATION_UPDATED", "LOCATION", String.valueOf(id),
                "Location updated", Map.of("code", location.getCode()));
        return LocationDtos.LocationResponse.from(location);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessLocation(#id)")
    public LocationDtos.LocationResponse deactivate(Long id) {
        Location location = requireLocation(id);
        location.setActive(false);
        auditService.record("LOCATION_DEACTIVATED", "LOCATION", String.valueOf(id),
                "Location deactivated", Map.of("code", location.getCode()));
        return LocationDtos.LocationResponse.from(location);
    }

    @PreAuthorize("@permissions.has('location:read')")
    @Transactional(readOnly = true)
    public PageResponse<LocationDtos.WarehouseResponse> listWarehouses(Boolean active, Pageable pageable) {
        List<Long> allowedIds = permittedLocations().stream().map(Location::getId).toList();
        List<Warehouse> allowed = warehouses.findAll().stream()
                .filter(w -> allowedIds.contains(w.getLocationId()))
                .filter(w -> active == null || w.isActive() == active)
                .sorted(Comparator.comparing(Warehouse::getCode)).toList();
        return page(allowed, pageable, LocationDtos.WarehouseResponse::from);
    }

    @PreAuthorize("@permissions.has('location:read') and @permissions.canAccessWarehouse(#id)")
    @Transactional(readOnly = true)
    public LocationDtos.WarehouseResponse getWarehouse(Long id) {
        return LocationDtos.WarehouseResponse.from(requireWarehouse(id));
    }

    @PreAuthorize("@permissions.has('location:manage')")
    public LocationDtos.WarehouseResponse createWarehouse(LocationDtos.CreateWarehouseRequest request) {
        requireLocation(request.locationId());
        requireLocationAccess(request.locationId());
        String code = request.code().trim().toUpperCase();
        if (warehouses.existsByCodeIgnoreCase(code)) throw new ConflictException("Warehouse code already exists");
        Warehouse saved = warehouses.save(new Warehouse(request.locationId(), code, request.name().trim(),
                request.description(), request.address()));
        auditService.record("WAREHOUSE_CREATED", "WAREHOUSE", String.valueOf(saved.getId()),
                "Warehouse created", Map.of("code", code, "locationId", request.locationId()));
        return LocationDtos.WarehouseResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#id)")
    public LocationDtos.WarehouseResponse updateWarehouse(Long id, LocationDtos.UpdateWarehouseRequest request) {
        Warehouse warehouse = requireWarehouse(id);
        warehouse.update(request.name().trim(), request.description(), request.address());
        auditService.record("WAREHOUSE_UPDATED", "WAREHOUSE", String.valueOf(id),
                "Warehouse updated", Map.of("code", warehouse.getCode()));
        return LocationDtos.WarehouseResponse.from(warehouse);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#id)")
    public LocationDtos.WarehouseResponse deactivateWarehouse(Long id) {
        Warehouse warehouse = requireWarehouse(id);
        warehouse.setActive(false);
        auditService.record("WAREHOUSE_DEACTIVATED", "WAREHOUSE", String.valueOf(id),
                "Warehouse deactivated", Map.of("code", warehouse.getCode()));
        return LocationDtos.WarehouseResponse.from(warehouse);
    }

    private void assertNoLocationCycle(Long id, Long parentLocationId) {
        java.util.Set<Long> visited = new java.util.HashSet<>();
        Long current = parentLocationId;
        while (current != null && visited.add(current)) {
            if (current.equals(id)) throw new ConflictException("Location hierarchy cycle detected");
            current = locations.findById(current).map(Location::getParentLocationId).orElse(null);
        }
    }

    private List<Location> permittedLocations() {
        BeboneUserDetails principal = currentPrincipal();
        if (principal.globalScope()) return locations.findAll();
        if (principal.locationScopes().isEmpty()) return List.of();
        return locations.findAllById(principal.locationScopes());
    }

    private void requireLocationAccess(Long locationId) {
        if (!permissions.canAccessLocation(locationId)) {
            throw new ForbiddenException("Location is outside your assigned scope");
        }
    }

    private Location requireLocation(Long id) {
        return locations.findById(id).orElseThrow(() -> new NotFoundException("Location not found"));
    }

    private Warehouse requireWarehouse(Long id) {
        return warehouses.findById(id).orElseThrow(() -> new NotFoundException("Warehouse not found"));
    }

    private BeboneUserDetails currentPrincipal() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof BeboneUserDetails details)) {
            throw new ForbiddenException("Authentication required");
        }
        return details;
    }

    private <T, R> PageResponse<R> page(List<T> items, Pageable pageable,
                                        java.util.function.Function<T, R> mapper) {
        int start = (int) Math.min(pageable.getOffset(), items.size());
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageResponse<>(items.subList(start, end).stream().map(mapper).toList(),
                pageable.getPageNumber(), pageable.getPageSize(), items.size(),
                (int) Math.ceil((double) items.size() / pageable.getPageSize()));
    }
}
