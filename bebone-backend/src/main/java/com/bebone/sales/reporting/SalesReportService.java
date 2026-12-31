package com.bebone.sales.reporting;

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
import com.bebone.security.PermissionGuard;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class SalesReportService {
    public record Filters(LocalDate from, LocalDate to, String status, Long customerId,
                          Long productId, Long warehouseId) {}

    private final SalesOrderRepository orders;
    private final CustomerRepository customers;
    private final WarehouseRepository warehouses;
    private final ProductRepository products;
    private final PermissionGuard permissions;

    public SalesReportService(SalesOrderRepository orders, CustomerRepository customers,
                              WarehouseRepository warehouses, ProductRepository products,
                              PermissionGuard permissions) {
        this.orders = orders; this.customers = customers; this.warehouses = warehouses;
        this.products = products; this.permissions = permissions;
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.OrderSummary> orderRegister(String status) {
        return orderRegister(new Filters(null, null, status, null, null, null));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.OrderSummary> orderRegister(Filters filters) {
        SalesOrder.Status filter = parseStatus(filters);
        List<Long> accessible = accessibleWarehouses(filters.warehouseId());
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, Warehouse> whMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        return orders.findAll().stream()
                .filter(o -> accessible.contains(o.getWarehouseId()))
                .filter(o -> matchesOrder(o, filters, filter))
                .sorted(Comparator.comparing(SalesOrder::getOrderDate).reversed().thenComparing(SalesOrder::getId).reversed())
                .map(o -> {
                    Customer c = customerMap.get(o.getCustomerId());
                    Warehouse w = whMap.get(o.getWarehouseId());
                    return new SalesReportDtos.OrderSummary(o.getId(), o.getOrderNumber(), o.getStatus().name(),
                            c == null ? null : c.getCustomerCode(), c == null ? null : c.getName(),
                            w == null ? null : w.getCode(), o.getCurrencyCode(), o.getGrandTotal(),
                            o.getOrderDate().toString());
                }).toList();
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.CustomerSummary> byCustomer(Long customerId) {
        return byCustomer(new Filters(null, null, null, customerId, null, null));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.CustomerSummary> byCustomer(Filters filters) {
        SalesOrder.Status statusFilter = parseStatus(filters);
        List<Long> accessible = accessibleWarehouses(filters.warehouseId());
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, List<SalesOrder>> grouped = orders.findAll().stream()
                .filter(o -> accessible.contains(o.getWarehouseId()))
                .filter(o -> o.getStatus() != SalesOrder.Status.REJECTED && o.getStatus() != SalesOrder.Status.CANCELLED)
                .filter(o -> matchesOrder(o, filters, statusFilter))
                .collect(Collectors.groupingBy(SalesOrder::getCustomerId));
        return grouped.entrySet().stream().map(e -> {
            Customer c = customerMap.get(e.getKey());
            BigDecimal total = e.getValue().stream().map(SalesOrder::getGrandTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new SalesReportDtos.CustomerSummary(e.getKey(), c == null ? null : c.getCustomerCode(),
                    c == null ? null : c.getName(), e.getValue().size(), total);
        }).sorted(Comparator.comparing(SalesReportDtos.CustomerSummary::customerName, Comparator.nullsLast(String::compareTo))).toList();
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.ProductSummary> byProduct(Long productId) {
        return byProduct(new Filters(null, null, null, null, productId, null));
    }

    @PreAuthorize("@permissions.has('sales:read')")
    public List<SalesReportDtos.ProductSummary> byProduct(Filters filters) {
        SalesOrder.Status statusFilter = parseStatus(filters);
        List<Long> accessible = accessibleWarehouses(filters.warehouseId());
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, List<SalesOrderLine>> grouped = new HashMap<>();
        for (SalesOrder order : orders.findAll()) {
            if (!accessible.contains(order.getWarehouseId())) continue;
            if (order.getStatus() == SalesOrder.Status.REJECTED || order.getStatus() == SalesOrder.Status.CANCELLED) continue;
            if (!matchesOrder(order, filters, statusFilter)) continue;
            for (SalesOrderLine line : order.getLines()) {
                if (filters.productId() != null && !line.getProductId().equals(filters.productId())) continue;
                grouped.computeIfAbsent(line.getProductId(), k -> new ArrayList<>()).add(line);
            }
        }
        return grouped.entrySet().stream().map(e -> {
            Product p = productMap.get(e.getKey());
            BigDecimal ordered = e.getValue().stream().map(SalesOrderLine::getOrderedQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal fulfilled = e.getValue().stream().map(SalesOrderLine::getFulfilledQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal total = e.getValue().stream().map(SalesOrderLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new SalesReportDtos.ProductSummary(e.getKey(), p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    ordered, fulfilled, total);
        }).sorted(Comparator.comparing(SalesReportDtos.ProductSummary::productSku, Comparator.nullsLast(String::compareTo))).toList();
    }

    private boolean matchesOrder(SalesOrder order, Filters filters, SalesOrder.Status status) {
        return (status == null || order.getStatus() == status)
                && (filters.from() == null || !order.getOrderDate().isBefore(filters.from()))
                && (filters.to() == null || !order.getOrderDate().isAfter(filters.to()))
                && (filters.customerId() == null || order.getCustomerId().equals(filters.customerId()))
                && (filters.warehouseId() == null || order.getWarehouseId().equals(filters.warehouseId()));
    }

    private SalesOrder.Status parseStatus(Filters filters) {
        return filters.status() == null || filters.status().isBlank()
                ? null : SalesOrder.Status.valueOf(filters.status().trim().toUpperCase());
    }

    private List<Long> accessibleWarehouses(Long requestedWarehouseId) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (requestedWarehouseId != null && !accessible.contains(requestedWarehouseId)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        return accessible;
    }
}
