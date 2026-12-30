package com.bebone.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class UnitOfMeasureDtos {
    private UnitOfMeasureDtos() {}

    public record CreateUnitRequest(
        @NotBlank @Size(max = 20) String code,
        @NotBlank @Size(max = 80) String name,
        @Size(max = 40) String dimension
    ) {}

    public record UpdateUnitRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 40) String dimension
    ) {}

    public record UnitResponse(Long id, String code, String name, String dimension) {
        public static UnitResponse from(UnitOfMeasure u) {
            return new UnitResponse(u.getId(), u.getCode(), u.getName(), u.getDimension());
        }
    }
}
