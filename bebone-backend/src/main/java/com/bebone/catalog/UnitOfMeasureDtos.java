package com.bebone.catalog;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public final class UnitOfMeasureDtos {
    private UnitOfMeasureDtos() {}

    public record CreateUnitRequest(
        @NotBlank @Size(max = 20) String code,
        @NotBlank @Size(max = 80) String name,
        @Size(max = 40) String dimension,
        @DecimalMin(value = "0.000001") @Digits(integer = 12, fraction = 6) BigDecimal conversionFactorToBase
    ) {
        public CreateUnitRequest(String code, String name, String dimension) {
            this(code, name, dimension, BigDecimal.ONE);
        }
    }

    public record UpdateUnitRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 40) String dimension,
        @DecimalMin(value = "0.000001") @Digits(integer = 12, fraction = 6) BigDecimal conversionFactorToBase
    ) {
        public UpdateUnitRequest(String name, String dimension) {
            this(name, dimension, null);
        }
    }

    public record UnitResponse(Long id, String code, String name, String dimension,
                               BigDecimal conversionFactorToBase, boolean active) {
        public static UnitResponse from(UnitOfMeasure u) {
            return new UnitResponse(u.getId(), u.getCode(), u.getName(), u.getDimension(),
                    u.getConversionFactorToBase(), u.isActive());
        }
    }
}
