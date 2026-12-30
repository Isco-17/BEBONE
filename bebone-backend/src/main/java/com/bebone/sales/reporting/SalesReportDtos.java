package com.bebone.sales.reporting;

import java.math.BigDecimal;

public final class SalesReportDtos {
    private SalesReportDtos() {}

    public record OrderSummary(Long orderId, String orderNumber, String status, String customerCode,
                               String customerName, String warehouseCode, String currencyCode,
                               BigDecimal grandTotal, String orderDate) {}

    public record CustomerSummary(Long customerId, String customerCode, String customerName,
                                  long orderCount, BigDecimal totalAmount) {}

    public record ProductSummary(Long productId, String productSku, String productName,
                                 BigDecimal orderedQuantity, BigDecimal fulfilledQuantity, BigDecimal totalAmount) {}
}
