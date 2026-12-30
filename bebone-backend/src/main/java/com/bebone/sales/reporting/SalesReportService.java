package com.bebone.sales.reporting;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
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
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class SalesReportService {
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
        SalesOrder.Status filter = status == null || status.isBlank() ? null : SalesOrder.Status.valueOf(status.trim().toUpperCase());
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, Warehouse> whMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        return orders.findAll().stream()
                .filter(o -> accessible.contains(o.getWarehouseId()))
                .filter(o -> filter == null || o.getStatus() == filter)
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
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, List<SalesOrder>> grouped = orders.findAll().stream()
                .filter(o -> accessible.contains(o.getWarehouseId()))
                .filter(o -> customerId == null || o.getCustomerId().equals(customerId))
                .filter(o -> o.getStatus() != SalesOrder.Status.REJECTED && o.getStatus() != SalesOrder.Status.CANCELLED)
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
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, List<SalesOrderLine>> grouped = new HashMap<>();
        for (SalesOrder order : orders.findAll()) {
            if (!accessible.contains(order.getWarehouseId())) continue;
            if (order.getStatus() == SalesOrder.Status.REJECTED || order.getStatus() == SalesOrder.Status.CANCELLED) continue;
            for (SalesOrderLine line : order.getLines()) {
                if (productId != null && !line.getProductId().equals(productId)) continue;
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
}
