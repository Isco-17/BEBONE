package com.bebone.reporting;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.common.ForbiddenException;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.sales.customer.Customer;
import com.bebone.sales.customer.CustomerRepository;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderLine;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.inventory.StockBalance;
import com.bebone.inventory.StockBalanceRepository;
import com.bebone.inventory.WarehouseStockThreshold;
import com.bebone.inventory.WarehouseStockThresholdRepository;
import com.bebone.security.PermissionGuard;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class BaselineReportService {
    private final StockBalanceRepository balances;
    private final WarehouseStockThresholdRepository thresholds;
    private final SalesOrderRepository orders;
    private final CustomerRepository customers;
    private final WarehouseRepository warehouses;
    private final ProductRepository products;
    private final PermissionGuard permissions;
    private final LocalizationProperties localization;

    public BaselineReportService(StockBalanceRepository balances,
                                 WarehouseStockThresholdRepository thresholds,
                                 SalesOrderRepository orders, CustomerRepository customers,
                                 WarehouseRepository warehouses, ProductRepository products,
                                 PermissionGuard permissions, LocalizationProperties localization) {
        this.balances = balances;
        this.thresholds = thresholds;
        this.orders = orders;
        this.customers = customers;
        this.warehouses = warehouses;
        this.products = products;
        this.permissions = permissions;
        this.localization = localization;
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public BaselineReportDtos.Envelope inventorySummary(Long warehouseId, Long productId, String q) {
        List<Long> accessible = accessibleWarehouses(warehouseId);
        Map<Long, Warehouse> warehouseMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<String, BigDecimal> thresholdMap = thresholds.findAll().stream().collect(Collectors.toMap(
                t -> t.getWarehouseId() + ":" + t.getProductId(), WarehouseStockThreshold::getLowStockThreshold));
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (StockBalance balance : balances.findAll()) {
            if (!accessible.contains(balance.getWarehouseId())) continue;
            if (productId != null && !balance.getProductId().equals(productId)) continue;
            String key = balance.getWarehouseId() + ":" + balance.getProductId();
            totals.merge(key, balance.getQuantityOnHand(), BigDecimal::add);
        }
        List<BaselineReportDtos.InventorySummaryRow> rows = totals.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> {
                    String[] parts = e.getKey().split(":");
                    Long whId = Long.valueOf(parts[0]);
                    Long pId = Long.valueOf(parts[1]);
                    Warehouse wh = warehouseMap.get(whId);
                    Product product = productMap.get(pId);
                    if (q != null && !q.isBlank()) {
                        String needle = q.toLowerCase();
                        String hay = ((wh == null ? "" : wh.getCode() + " " + wh.getName()) + " "
                                + (product == null ? "" : product.getSku() + " " + product.getName())).toLowerCase();
                        if (!hay.contains(needle)) return null;
                    }
                    BigDecimal threshold = thresholdMap.getOrDefault(e.getKey(),
                            product == null || product.getLowStockThreshold() == null
                                    ? BigDecimal.ZERO : product.getLowStockThreshold());
                    return new BaselineReportDtos.InventorySummaryRow(whId,
                            wh == null ? null : wh.getCode(), wh == null ? null : wh.getName(),
                            pId, product == null ? null : product.getSku(), product == null ? null : product.getName(),
                            e.getValue(), threshold, e.getValue().compareTo(threshold) <= 0);
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(BaselineReportDtos.InventorySummaryRow::warehouseCode, Comparator.nullsLast(String::compareTo))
                        .thenComparing(BaselineReportDtos.InventorySummaryRow::productSku, Comparator.nullsLast(String::compareTo)))
                .toList();
        return envelope("inventory-summary",
                ReportExportService.nullSafeMap("warehouseId", warehouseId, "productId", productId, "q", q), rows);
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public BaselineReportDtos.Envelope salesSummary(LocalDate from, LocalDate to, Long customerId,
                                                    Long productId, Long warehouseId,
                                                    String status, String groupBy) {
        List<Long> accessible = accessibleWarehouses(warehouseId);
        SalesOrder.Status statusFilter = status == null || status.isBlank()
                ? null : SalesOrder.Status.valueOf(status.trim().toUpperCase());
        String grouping = groupBy == null || groupBy.isBlank() ? "customer" : groupBy.toLowerCase();
        if (!Set.of("order", "customer", "product", "warehouse").contains(grouping)) {
            throw new IllegalArgumentException("Unsupported groupBy: " + groupBy);
        }
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, Warehouse> warehouseMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<String, BaselineReportDtos.SalesSummaryRow> grouped = new LinkedHashMap<>();
        for (SalesOrder order : orders.findAll()) {
            if (!accessible.contains(order.getWarehouseId())) continue;
            if (statusFilter != null && order.getStatus() != statusFilter) continue;
            if (from != null && order.getOrderDate().isBefore(from)) continue;
            if (to != null && order.getOrderDate().isAfter(to)) continue;
            if (customerId != null && !order.getCustomerId().equals(customerId)) continue;
            if (warehouseId != null && !order.getWarehouseId().equals(warehouseId)) continue;
            if ("product".equals(grouping)) {
                for (SalesOrderLine line : order.getLines()) {
                    if (productId != null && !line.getProductId().equals(productId)) continue;
                    Product p = productMap.get(line.getProductId());
                    String key = "product:" + line.getProductId();
                    grouped.compute(key, (k, existing) -> existing == null
                            ? new BaselineReportDtos.SalesSummaryRow("product",
                                    String.valueOf(line.getProductId()), p == null ? null : p.getSku() + " " + p.getName(),
                                    1, line.getLineTotal(), order.getCurrencyCode())
                            : new BaselineReportDtos.SalesSummaryRow("product", existing.groupKey(), existing.groupLabel(),
                                    existing.orderCount() + 1, existing.grossTotal().add(line.getLineTotal()), order.getCurrencyCode()));
                }
            } else {
                if (productId != null && order.getLines().stream().noneMatch(l -> l.getProductId().equals(productId))) continue;
                String key;
                String label;
                switch (grouping) {
                    case "order" -> {
                        key = "order:" + order.getId();
                        label = order.getOrderNumber();
                    }
                    case "warehouse" -> {
                        Warehouse w = warehouseMap.get(order.getWarehouseId());
                        key = "warehouse:" + order.getWarehouseId();
                        label = w == null ? null : w.getCode();
                    }
                    default -> {
                        Customer c = customerMap.get(order.getCustomerId());
                        key = "customer:" + order.getCustomerId();
                        label = c == null ? null : c.getCustomerCode() + " " + c.getName();
                    }
                }
                grouped.compute(key, (k, existing) -> existing == null
                        ? new BaselineReportDtos.SalesSummaryRow(grouping,
                                key.substring(key.indexOf(':') + 1), label, 1,
                                order.getGrandTotal(), order.getCurrencyCode())
                        : new BaselineReportDtos.SalesSummaryRow(grouping, existing.groupKey(), existing.groupLabel(),
                                existing.orderCount() + 1, existing.grossTotal().add(order.getGrandTotal()), order.getCurrencyCode()));
            }
        }
        List<BaselineReportDtos.SalesSummaryRow> rows = grouped.values().stream()
                .sorted(Comparator.comparing(BaselineReportDtos.SalesSummaryRow::groupLabel, Comparator.nullsLast(String::compareTo)))
                .toList();
        return envelope("sales-summary",
                ReportExportService.nullSafeMap("from", from, "to", to,
                        "customerId", customerId, "productId", productId,
                        "warehouseId", warehouseId, "status", status, "groupBy", grouping), rows);
    }

    private BaselineReportDtos.Envelope envelope(String reportName, Map<String, Object> filters, List<?> rows) {
        return new BaselineReportDtos.Envelope(reportName,
                OffsetDateTime.now(ZoneOffset.UTC).toString(), localization.getTimezone(),
                localization.getCurrency(), true, ReportExportService.NON_STATUTORY_LABEL, filters, rows);
    }

    private List<Long> accessibleWarehouses(Long requested) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (requested != null && !accessible.contains(requested)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        return accessible;
    }
}
