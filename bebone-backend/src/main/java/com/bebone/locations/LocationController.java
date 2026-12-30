package com.bebone.locations;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Locations", description = "Location and warehouse master data with scope enforcement")
public class LocationController {
    private final LocationService service;

    public LocationController(LocationService service) { this.service = service; }

    @GetMapping("/locations")
    @Operation(summary = "List permitted locations (permission: location:read)")
    public PageResponse<LocationDtos.LocationResponse> listLocations(
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "code") Pageable pageable) {
        return service.list(active, pageable);
    }

    @GetMapping("/locations/{id}")
    @Operation(summary = "Get a permitted location (location scope enforced)")
    public LocationDtos.LocationResponse getLocation(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/locations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a location (permission: location:manage)")
    public LocationDtos.LocationResponse createLocation(@Valid @RequestBody LocationDtos.CreateLocationRequest request) {
        return service.create(request);
    }

    @PutMapping("/locations/{id}")
    @Operation(summary = "Update a permitted location")
    public LocationDtos.LocationResponse updateLocation(@PathVariable Long id,
            @Valid @RequestBody LocationDtos.UpdateLocationRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/locations/{id}/deactivate")
    @Operation(summary = "Deactivate a permitted location")
    public LocationDtos.LocationResponse deactivateLocation(@PathVariable Long id) {
        return service.deactivate(id);
    }

    @GetMapping("/warehouses")
    @Operation(summary = "List permitted warehouses (permission: location:read)")
    public PageResponse<LocationDtos.WarehouseResponse> listWarehouses(
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "code") Pageable pageable) {
        return service.listWarehouses(active, pageable);
    }

    @GetMapping("/warehouses/{id}")
    @Operation(summary = "Get a permitted warehouse (location scope enforced)")
    public LocationDtos.WarehouseResponse getWarehouse(@PathVariable Long id) {
        return service.getWarehouse(id);
    }

    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a warehouse in a permitted location")
    public LocationDtos.WarehouseResponse createWarehouse(
            @Valid @RequestBody LocationDtos.CreateWarehouseRequest request) {
        return service.createWarehouse(request);
    }

    @PutMapping("/warehouses/{id}")
    @Operation(summary = "Update a permitted warehouse")
    public LocationDtos.WarehouseResponse updateWarehouse(@PathVariable Long id,
            @Valid @RequestBody LocationDtos.UpdateWarehouseRequest request) {
        return service.updateWarehouse(id, request);
    }

    @PostMapping("/warehouses/{id}/deactivate")
    @Operation(summary = "Deactivate a permitted warehouse")
    public LocationDtos.WarehouseResponse deactivateWarehouse(@PathVariable Long id) {
        return service.deactivateWarehouse(id);
    }
}
