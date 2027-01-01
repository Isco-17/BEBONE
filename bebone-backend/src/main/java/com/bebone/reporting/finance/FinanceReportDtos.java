package com.bebone.reporting.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class FinanceReportDtos {
    private FinanceReportDtos() {}

    public record ReportMeta(String reportName, OffsetDateTime generatedAt, String timezone, String currency,
                             boolean nonStatutory, String financeBoundaryLabel, String kpiDefinition,
                             Map<String, Object> filters) {}

    public record Envelope<T>(ReportMeta meta, List<T> rows, Map<String, Object> totals) {}

    public record SalesRow(LocalDate periodStart, String customerName, String productSku, String productName,
                           String categoryName, String status, String salesOfficer,
                           long orderCount, BigDecimal grossSalesValue, BigDecimal discountTotal,
                           BigDecimal returnValue, BigDecimal netSalesValue) {}

    public record SalesProductRow(String productSku, String productName, String categoryName,
                                  BigDecimal orderedQuantity, BigDecimal fulfilledQuantity,
                                  BigDecimal returnedQuantity, BigDecimal grossValue, BigDecimal netValue) {}

    public record ProcurementRow(String supplierName, String poNumber, String status, LocalDate orderDate,
                                 BigDecimal orderedQuantity, BigDecimal receivedQuantity, BigDecimal rejectedQuantity,
                                 BigDecimal openCommitmentValue, BigDecimal orderedValue) {}

    public record InventoryPositionRow(Long warehouseId, String warehouseCode, String productSku, String productName,
                                      BigDecimal onHandQuantity, BigDecimal inboundMovementQty, BigDecimal outboundMovementQty,
                                      BigDecimal lowStockThreshold, boolean lowStock) {}

    public record InventoryValuationRow(Long warehouseId, String warehouseCode, String productSku, String productName,
                                        BigDecimal onHandQuantity, BigDecimal unitCost, BigDecimal totalValue,
                                        String costingMethod, String valuationStatus, String assumption) {}

    public record ReturnsRow(String sourceType, String reference, String status, LocalDate date,
                             String productSku, BigDecimal quantity, BigDecimal value, String reason) {}

    public record DistributionRow(String consignmentNumber, String status, LocalDate dispatchDate,
                                  String destination, BigDecimal dispatchedQuantity, BigDecimal deliveredQuantity,
                                  String outcome) {}

    public record DashboardKpi(String key, String label, Object value, String definition) {}

    public record DashboardResponse(ReportMeta meta, List<DashboardKpi> kpis, Map<String, Object> sections) {}

    public record ExportJobResponse(Long id, String reportName, String format, String status,
                                    OffsetDateTime requestedAt, OffsetDateTime completedAt, OffsetDateTime expiresAt,
                                    Integer rowCount, String fileName, String downloadPath, String message) {}
}
