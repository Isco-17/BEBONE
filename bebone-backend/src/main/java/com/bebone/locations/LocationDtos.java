package com.bebone.locations;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class LocationDtos {
    private LocationDtos() {}

    public record CreateLocationRequest(
        @NotBlank @Size(max = 40) String code,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 40) String type,
        Long parentLocationId
    ) {}

    public record UpdateLocationRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 40) String type,
        Long parentLocationId
    ) {}

    public record LocationResponse(
        Long id, String code, String name, String type, Long parentLocationId, boolean active
    ) {
        public static LocationResponse from(Location l) {
            return new LocationResponse(l.getId(), l.getCode(), l.getName(), l.getType(),
                    l.getParentLocationId(), l.isActive());
        }
    }

    public record CreateWarehouseRequest(
        @NotNull Long locationId,
        @NotBlank @Size(max = 40) String code,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 500) String description,
        @Size(max = 500) String address
    ) {
        public CreateWarehouseRequest(Long locationId, String code, String name) {
            this(locationId, code, name, null, null);
        }
    }

    public record UpdateWarehouseRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 500) String description,
        @Size(max = 500) String address
    ) {
        public UpdateWarehouseRequest(String name) { this(name, null, null); }
    }

    public record WarehouseStatusRequest(@NotNull Boolean active) {}

    public record WarehouseResponse(
        Long id, Long locationId, String code, String name, String description, String address,
        boolean active, java.time.OffsetDateTime createdAt, java.time.OffsetDateTime updatedAt
    ) {
        public static WarehouseResponse from(Warehouse w) {
            return new WarehouseResponse(w.getId(), w.getLocationId(), w.getCode(), w.getName(),
                    w.getDescription(), w.getAddress(), w.isActive(), w.getCreatedAt(), w.getUpdatedAt());
        }
    }

    public record CreateStorageLocationRequest(
        @NotBlank @Size(max = 40) String code,
        @NotBlank @Size(max = 120) String name
    ) {}

    public record UpdateStorageLocationRequest(@NotBlank @Size(max = 120) String name) {}

    public record StorageLocationResponse(
        Long id, Long warehouseId, String code, String name, boolean active
    ) {
        public static StorageLocationResponse from(StorageLocation location) {
            return new StorageLocationResponse(location.getId(), location.getWarehouseId(),
                    location.getCode(), location.getName(), location.isActive());
        }
    }

    public record AssignWarehouseAccessRequest(
        @NotNull Long userId,
        @NotNull WarehouseAccess.AccessLevel accessLevel
    ) {}

    public record WarehouseAccessResponse(
        Long id, Long userId, String username, Long warehouseId,
        WarehouseAccess.AccessLevel accessLevel, boolean active
    ) {
        public static WarehouseAccessResponse from(WarehouseAccess access) {
            return new WarehouseAccessResponse(access.getId(), access.getUserId(),
                    access.getUsername(), access.getWarehouseId(), access.getAccessLevel(),
                    access.isActive());
        }
    }
}
