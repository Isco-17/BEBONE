package com.bebone.catalog;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record ProductResponse(
    Long id,
    String sku,
    String name,
    String description,
    Long categoryId,
    Long baseUomId,
    boolean active,
    Product.TrackingPolicy trackingPolicy,
    BigDecimal lowStockThreshold,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getId(), p.getSku(), p.getName(), p.getDescription(),
                p.getCategoryId(), p.getBaseUomId(), p.isActive(), p.getTrackingPolicy(),
                p.getLowStockThreshold(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
