package com.bebone.locations;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/warehouses")
@Tag(name = "Warehouse Management", description = "Warehouse status, storage locations and user warehouse access")
public class WarehouseController {
    private final WarehouseService service;

    public WarehouseController(WarehouseService service) { this.service = service; }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a warehouse (permission: location:manage)")
    public LocationDtos.WarehouseResponse setStatus(@PathVariable Long id,
            @Valid @RequestBody LocationDtos.WarehouseStatusRequest request) {
        return service.setStatus(id, request.active());
    }

    @GetMapping("/{warehouseId}/locations")
    @Operation(summary = "List storage locations in a warehouse (permission: location:read)")
    public List<LocationDtos.StorageLocationResponse> listLocations(@PathVariable Long warehouseId) {
        return service.listLocations(warehouseId);
    }

    @PostMapping("/{warehouseId}/locations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a storage location (permission: location:manage)")
    public LocationDtos.StorageLocationResponse createLocation(@PathVariable Long warehouseId,
            @Valid @RequestBody LocationDtos.CreateStorageLocationRequest request) {
        return service.createLocation(warehouseId, request);
    }

    @PatchMapping("/{warehouseId}/locations/{locationId}/status")
    @Operation(summary = "Activate or deactivate a storage location (permission: location:manage)")
    public LocationDtos.StorageLocationResponse setLocationStatus(@PathVariable Long warehouseId,
            @PathVariable Long locationId, @Valid @RequestBody LocationDtos.WarehouseStatusRequest request) {
        return service.setLocationStatus(warehouseId, locationId, request.active());
    }

    @GetMapping("/{warehouseId}/users")
    @Operation(summary = "List user access assignments for a warehouse (permission: location:manage)")
    public List<LocationDtos.WarehouseAccessResponse> listAccess(@PathVariable Long warehouseId) {
        return service.listAccess(warehouseId);
    }

    @PostMapping("/{warehouseId}/users")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Assign or update user warehouse access (permission: location:manage)")
    public LocationDtos.WarehouseAccessResponse assignAccess(@PathVariable Long warehouseId,
            @Valid @RequestBody LocationDtos.AssignWarehouseAccessRequest request) {
        return service.assignAccess(warehouseId, request);
    }

    @DeleteMapping("/{warehouseId}/users/{userId}")
    @Operation(summary = "Revoke user warehouse access (permission: location:manage)")
    public void revokeAccess(@PathVariable Long warehouseId, @PathVariable Long userId) {
        service.revokeAccess(warehouseId, userId);
    }
}
