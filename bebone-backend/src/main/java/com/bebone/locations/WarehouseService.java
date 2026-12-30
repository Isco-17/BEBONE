package com.bebone.locations;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.security.PermissionGuard;
import com.bebone.users.User;
import com.bebone.users.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@Transactional
public class WarehouseService {
    private final WarehouseRepository warehouses;
    private final StorageLocationRepository storageLocations;
    private final WarehouseAccessRepository access;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final AuditService auditService;

    public WarehouseService(WarehouseRepository warehouses, StorageLocationRepository storageLocations,
                            WarehouseAccessRepository access, UserRepository users,
                            PermissionGuard permissions, AuditService auditService) {
        this.warehouses = warehouses;
        this.storageLocations = storageLocations;
        this.access = access;
        this.users = users;
        this.permissions = permissions;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#id)")
    public LocationDtos.WarehouseResponse setStatus(Long id, Boolean active) {
        Warehouse warehouse = requireWarehouse(id);
        if (warehouse.isActive() == active) {
            return LocationDtos.WarehouseResponse.from(warehouse);
        }
        warehouse.setActive(active);
        auditService.record(active ? "WAREHOUSE_ACTIVATED" : "WAREHOUSE_DEACTIVATED",
                "WAREHOUSE", String.valueOf(id), "Warehouse status changed",
                Map.of("code", warehouse.getCode(), "active", active));
        return LocationDtos.WarehouseResponse.from(warehouse);
    }

    @PreAuthorize("@permissions.has('location:read') and @permissions.canAccessWarehouse(#warehouseId)")
    @Transactional(readOnly = true)
    public List<LocationDtos.StorageLocationResponse> listLocations(Long warehouseId) {
        requireWarehouse(warehouseId);
        return storageLocations.findByWarehouseIdOrderByCode(warehouseId).stream()
                .map(LocationDtos.StorageLocationResponse::from).toList();
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public LocationDtos.StorageLocationResponse createLocation(Long warehouseId,
            LocationDtos.CreateStorageLocationRequest request) {
        Warehouse warehouse = requireWarehouse(warehouseId);
        if (!warehouse.isActive()) throw new ConflictException("Cannot add a location to an inactive warehouse");
        String code = request.code().trim().toUpperCase();
        if (storageLocations.existsByWarehouseIdAndCodeIgnoreCase(warehouseId, code)) {
            throw new ConflictException("Storage location code already exists in this warehouse");
        }
        StorageLocation saved = storageLocations.save(
                new StorageLocation(warehouseId, code, request.name().trim()));
        auditService.record("STORAGE_LOCATION_CREATED", "STORAGE_LOCATION", String.valueOf(saved.getId()),
                "Storage location created", Map.of("warehouseId", warehouseId, "code", code));
        return LocationDtos.StorageLocationResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public LocationDtos.StorageLocationResponse setLocationStatus(Long warehouseId, Long locationId, Boolean active) {
        requireWarehouse(warehouseId);
        StorageLocation location = storageLocations.findById(locationId)
                .orElseThrow(() -> new NotFoundException("Storage location not found"));
        if (!location.getWarehouseId().equals(warehouseId)) {
            throw new ForbiddenException("Storage location does not belong to this warehouse");
        }
        location.setActive(active);
        auditService.record(active ? "STORAGE_LOCATION_ACTIVATED" : "STORAGE_LOCATION_DEACTIVATED",
                "STORAGE_LOCATION", String.valueOf(locationId), "Storage location status changed",
                Map.of("warehouseId", warehouseId, "code", location.getCode()));
        return LocationDtos.StorageLocationResponse.from(location);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public List<LocationDtos.WarehouseAccessResponse> listAccess(Long warehouseId) {
        requireWarehouse(warehouseId);
        return access.findByWarehouseIdOrderByUserId(warehouseId).stream()
                .map(LocationDtos.WarehouseAccessResponse::from).toList();
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public LocationDtos.WarehouseAccessResponse assignAccess(Long warehouseId,
            LocationDtos.AssignWarehouseAccessRequest request) {
        Warehouse warehouse = requireWarehouse(warehouseId);
        User user = users.findById(request.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        if (user.getStatus() != User.Status.ACTIVE) {
            throw new ConflictException("Cannot assign warehouse access to a disabled user");
        }
        WarehouseAccess assignment = access.findByUserIdAndWarehouseId(request.userId(), warehouseId)
                .orElseGet(() -> new WarehouseAccess(request.userId(), warehouseId, request.accessLevel()));
        boolean created = assignment.getId() == null;
        assignment.update(request.accessLevel(), true);
        WarehouseAccess saved = access.save(assignment);
        auditService.record(created ? "WAREHOUSE_ACCESS_GRANTED" : "WAREHOUSE_ACCESS_UPDATED",
                "WAREHOUSE_ACCESS", String.valueOf(saved.getId()), "User warehouse access assigned",
                Map.of("warehouseId", warehouseId, "warehouseCode", warehouse.getCode(),
                        "userId", request.userId(), "username", user.getUsername(),
                        "accessLevel", request.accessLevel().name()));
        return LocationDtos.WarehouseAccessResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('location:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public void revokeAccess(Long warehouseId, Long userId) {
        Warehouse warehouse = requireWarehouse(warehouseId);
        WarehouseAccess assignment = access.findByUserIdAndWarehouseId(userId, warehouseId)
                .orElseThrow(() -> new NotFoundException("Warehouse access assignment not found"));
        assignment.update(WarehouseAccess.AccessLevel.VIEW, false);
        auditService.record("WAREHOUSE_ACCESS_REVOKED", "WAREHOUSE_ACCESS",
                String.valueOf(assignment.getId()), "User warehouse access revoked",
                Map.of("warehouseId", warehouseId, "warehouseCode", warehouse.getCode(), "userId", userId));
    }

    private Warehouse requireWarehouse(Long id) {
        return warehouses.findById(id).orElseThrow(() -> new NotFoundException("Warehouse not found"));
    }
}
