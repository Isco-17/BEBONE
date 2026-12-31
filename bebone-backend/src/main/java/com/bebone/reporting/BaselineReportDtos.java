package com.bebone.reporting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class BaselineReportDtos {
    private BaselineReportDtos() {}

    public record Envelope(
            String reportName,
            String generatedAt,
            String timezone,
            String currency,
            boolean nonStatutory,
            String financeBoundaryLabel,
            Map<String, Object> filters,
            List<?> rows
    ) {}

    public record InventorySummaryRow(
            Long warehouseId, String warehouseCode, String warehouseName,
            Long productId, String productSku, String productName,
            BigDecimal quantityOnHand, BigDecimal lowStockThreshold, boolean lowStock
    ) {}

    public record SalesSummaryRow(
            String groupBy, String groupKey, String groupLabel,
            long orderCount, BigDecimal grossTotal, String currency
    ) {}
}
