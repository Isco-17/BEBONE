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
        @NotBlank @Size(max = 120) String name
    ) {}

    public record UpdateWarehouseRequest(@NotBlank @Size(max = 120) String name) {}

    public record WarehouseResponse(
        Long id, Long locationId, String code, String name, boolean active
    ) {
        public static WarehouseResponse from(Warehouse w) {
            return new WarehouseResponse(w.getId(), w.getLocationId(), w.getCode(), w.getName(), w.isActive());
        }
    }
}
