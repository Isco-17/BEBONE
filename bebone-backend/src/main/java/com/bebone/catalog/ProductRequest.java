package com.bebone.catalog;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ProductRequest(
    @NotBlank @Size(max = 50) String sku,
    @NotBlank @Size(max = 180) String name,
    @Size(max = 1000) String description,
    @NotNull Long categoryId,
    @NotNull Long baseUomId,
    Product.TrackingPolicy trackingPolicy,
    @DecimalMin(value = "0.0", inclusive = false) BigDecimal lowStockThreshold
) {
    public ProductRequest(String sku, String name, String description, Long categoryId, Long baseUomId) {
        this(sku, name, description, categoryId, baseUomId, null, null);
    }
}
