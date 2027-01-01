package com.bebone.reporting.finance;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.common.ForbiddenException;
import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentRepository;
import com.bebone.distribution.delivery.DeliveryAttempt;
import com.bebone.distribution.delivery.DeliveryAttemptRepository;
import com.bebone.distribution.returns.ReturnCase;
import com.bebone.distribution.returns.ReturnCaseRepository;
import com.bebone.inventory.StockBalance;
import com.bebone.inventory.StockBalanceRepository;
import com.bebone.inventory.StockMovement;
import com.bebone.inventory.StockMovementRepository;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.procurement.goodsreceipt.GoodsReceipt;
import com.bebone.procurement.goodsreceipt.GoodsReceiptLine;
import com.bebone.procurement.goodsreceipt.GoodsReceiptRepository;
import com.bebone.procurement.purchaseorder.PurchaseOrder;
import com.bebone.procurement.purchaseorder.PurchaseOrderLine;
import com.bebone.procurement.purchaseorder.PurchaseOrderRepository;
import com.bebone.reporting.LocalizationProperties;
import com.bebone.reporting.ReportExportService;
import com.bebone.sales.customer.Customer;
import com.bebone.sales.customer.CustomerRepository;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderLine;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.security.PermissionGuard;
import com.bebone.supplier.Supplier;
import com.bebone.supplier.SupplierRepository;
import com.bebone.users.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class FinanceReportingService {
    public static final String COSTING_METHOD = "WEIGHTED_AVERAGE_RECEIPT_COST";
    public static final String SALES_KPI_DEF = "Gross sales includes APPROVED/PARTIALLY_FULFILLED/FULFILLED/CLOSED sales orders. Net sales = gross - returns (posted/accepted return quantities valued at sales line unit price). Draft/submitted/rejected/cancelled orders excluded from sales KPIs.";
    public static final String INVENTORY_DEF = "Stock on hand is derived from posted inventory ledger balances/movements. Valuation uses weighted average receipt cost from posted purchase-order receipts when available; items without cost are reported as UNVALUED.";
    public static final String PROCUREMENT_DEF = "Open purchase commitment = ordered value minus received value for approved/issued/partially received POs (cancelled/closed excluded).";
    public static final String RETURNS_DEF = "Returns include customer return cases and procurement rejected quantities from posted goods receipts.";
    public static final String DISTRIBUTION_DEF = "Delivery success rate = delivered consignments / dispatched consignments in scope (dispatched includes DISPATCHED/IN_TRANSIT/PARTIALLY_DELIVERED/DELIVERED/FAILED/CLOSED).";

    private final SalesOrderRepository salesOrders;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final PurchaseOrderRepository purchaseOrders;
    private final GoodsReceiptRepository goodsReceipts;
    private final SupplierRepository suppliers;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final ConsignmentRepository consignments;
    private final DeliveryAttemptRepository deliveryAttempts;
    private final ReturnCaseRepository returnCases;
    private final UserRepository users;
    private final PermissionGuard permissions;
    private final LocalizationProperties localization;
    private final AuditService audit;

    public FinanceReportingService(SalesOrderRepository salesOrders, CustomerRepository customers,
                                   ProductRepository products, WarehouseRepository warehouses,
                                   PurchaseOrderRepository purchaseOrders, GoodsReceiptRepository goodsReceipts,
                                   SupplierRepository suppliers, StockBalanceRepository balances,
                                   StockMovementRepository movements, ConsignmentRepository consignments,
                                   DeliveryAttemptRepository deliveryAttempts, ReturnCaseRepository returnCases,
                                   UserRepository users, PermissionGuard permissions,
                                   LocalizationProperties localization, AuditService audit) {
        this.salesOrders = salesOrders; this.customers = customers; this.products = products;
        this.warehouses = warehouses; this.purchaseOrders = purchaseOrders; this.goodsReceipts = goodsReceipts;
        this.suppliers = suppliers; this.balances = balances; this.movements = movements;
        this.consignments = consignments; this.deliveryAttempts = deliveryAttempts; this.returnCases = returnCases;
        this.users = users; this.permissions = permissions; this.localization = localization; this.audit = audit;
    }

    private static final Set<SalesOrder.Status> SALES_KPI_STATUSES = EnumSet.of(
            SalesOrder.Status.APPROVED, SalesOrder.Status.PARTIALLY_FULFILLED,
            SalesOrder.Status.FULFILLED, SalesOrder.Status.CLOSED);

    @PreAuthorize("@permissions.has('sales:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.SalesRow> salesSummary(LocalDate from, LocalDate to, Long customerId,
                                                                              Long productId, Long warehouseId, String status) {
        SalesOrder.Status statusFilter = parseSalesStatus(status);
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Customer> customerMap = customers.findAll().stream().collect(Collectors.toMap(Customer::getId, c -> c));
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> userNames = userNameMap();
        Map<Long, BigDecimal> returnQtyBySoLine = returnQtyBySalesOrderLine();

        Map<String, FinanceReportDtos.SalesRow> grouped = new LinkedHashMap<>();
        for (SalesOrder o : salesOrders.findAll()) {
            if (!scope.contains(o.getWarehouseId())) continue;
            if (statusFilter != null && o.getStatus() != statusFilter) continue;
            if (!SALES_KPI_STATUSES.contains(o.getStatus()) && statusFilter == null) continue;
            if (from != null && o.getOrderDate().isBefore(from)) continue;
            if (to != null && o.getOrderDate().isAfter(to)) continue;
            if (customerId != null && !o.getCustomerId().equals(customerId)) continue;
            Customer c = customerMap.get(o.getCustomerId());
            String officer = userNames.get(o.getCreatedBy());
            LocalDate period = o.getOrderDate().withDayOfMonth(1);
            for (SalesOrderLine l : o.getLines()) {
                if (productId != null && !l.getProductId().equals(productId)) continue;
                Product p = productMap.get(l.getProductId());
                BigDecimal returnedQty = returnQtyBySoLine.getOrDefault(l.getId(), BigDecimal.ZERO).min(l.getOrderedQuantity());
                BigDecimal gross = money(l.getLineTotal());
                BigDecimal discount = money(l.getDiscountAmount());
                BigDecimal returnValue = money(returnedQty.multiply(l.getUnitPrice()));
                BigDecimal net = gross.subtract(returnValue);
                if (net.compareTo(BigDecimal.ZERO) < 0) net = BigDecimal.ZERO;
                String key = period + "|" + o.getCustomerId() + "|" + l.getProductId() + "|" + o.getStatus() + "|" + o.getCreatedBy();
                FinanceReportDtos.SalesRow prev = grouped.get(key);
                grouped.put(key, new FinanceReportDtos.SalesRow(period,
                        c == null ? null : c.getName(), p == null ? null : p.getSku(), p == null ? null : p.getName(),
                        null, o.getStatus().name(), officer,
                        (prev == null ? 0 : prev.orderCount()) + 1,
                        (prev == null ? BigDecimal.ZERO : prev.grossSalesValue()).add(gross),
                        (prev == null ? BigDecimal.ZERO : prev.discountTotal()).add(discount),
                        (prev == null ? BigDecimal.ZERO : prev.returnValue()).add(returnValue),
                        (prev == null ? BigDecimal.ZERO : prev.netSalesValue()).add(net)));
            }
        }
        List<FinanceReportDtos.SalesRow> rows = grouped.values().stream()
                .sorted(Comparator.comparing(FinanceReportDtos.SalesRow::periodStart).reversed()
                        .thenComparing(FinanceReportDtos.SalesRow::customerName, Comparator.nullsLast(String::compareTo)))
                .toList();
        return envelope("sales-summary", SALES_KPI_DEF, map("from", from, "to", to, "customerId", customerId, "productId", productId, "warehouseId", warehouseId, "status", statusFilter), rows,
                Map.of("grossSalesValue", sum(rows, FinanceReportDtos.SalesRow::grossSalesValue),
                        "discountTotal", sum(rows, FinanceReportDtos.SalesRow::discountTotal),
                        "returnValue", sum(rows, FinanceReportDtos.SalesRow::returnValue),
                        "netSalesValue", sum(rows, FinanceReportDtos.SalesRow::netSalesValue)));
    }

    @PreAuthorize("@permissions.has('sales:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.SalesProductRow> salesByProduct(LocalDate from, LocalDate to, Long productId, Long warehouseId, String status) {
        SalesOrder.Status statusFilter = parseSalesStatus(status);
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Product> productMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, BigDecimal> returnQtyBySoLine = returnQtyBySalesOrderLine();
        Map<Long, FinanceReportDtos.SalesProductRow> grouped = new LinkedHashMap<>();
        for (SalesOrder o : salesOrders.findAll()) {
            if (!scope.contains(o.getWarehouseId())) continue;
            if (statusFilter != null && o.getStatus() != statusFilter) continue;
            if (!SALES_KPI_STATUSES.contains(o.getStatus()) && statusFilter == null) continue;
            if (from != null && o.getOrderDate().isBefore(from)) continue;
            if (to != null && o.getOrderDate().isAfter(to)) continue;
            for (SalesOrderLine l : o.getLines()) {
                if (productId != null && !l.getProductId().equals(productId)) continue;
                Product p = productMap.get(l.getProductId());
                BigDecimal returnedQty = returnQtyBySoLine.getOrDefault(l.getId(), BigDecimal.ZERO).min(l.getOrderedQuantity());
                BigDecimal gross = money(l.getLineTotal());
                BigDecimal net = gross.subtract(money(returnedQty.multiply(l.getUnitPrice())));
                if (net.compareTo(BigDecimal.ZERO) < 0) net = BigDecimal.ZERO;
                FinanceReportDtos.SalesProductRow prev = grouped.get(l.getProductId());
                grouped.put(l.getProductId(), new FinanceReportDtos.SalesProductRow(
                        p == null ? null : p.getSku(), p == null ? null : p.getName(), null,
                        (prev == null ? BigDecimal.ZERO : prev.orderedQuantity()).add(l.getOrderedQuantity()),
                        (prev == null ? BigDecimal.ZERO : prev.fulfilledQuantity()).add(l.getFulfilledQuantity()),
                        (prev == null ? BigDecimal.ZERO : prev.returnedQuantity()).add(returnedQty),
                        (prev == null ? BigDecimal.ZERO : prev.grossValue()).add(gross),
                        (prev == null ? BigDecimal.ZERO : prev.netValue()).add(net)));
            }
        }
        List<FinanceReportDtos.SalesProductRow> rows = grouped.values().stream()
                .sorted(Comparator.comparing(FinanceReportDtos.SalesProductRow::productSku, Comparator.nullsLast(String::compareTo))).toList();
        return envelope("sales-by-product", SALES_KPI_DEF, map("from", from, "to", to, "productId", productId, "warehouseId", warehouseId, "status", statusFilter), rows,
                Map.of("grossValue", sum(rows, FinanceReportDtos.SalesProductRow::grossValue), "netValue", sum(rows, FinanceReportDtos.SalesProductRow::netValue)));
    }

    @PreAuthorize("@permissions.has('procurement:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.ProcurementRow> procurementSummary(LocalDate from, LocalDate to, Long supplierId, Long warehouseId, String status) {
        PurchaseOrder.Status statusFilter = parsePoStatus(status);
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Supplier> supplierMap = suppliers.findAll().stream().collect(Collectors.toMap(Supplier::getId, s -> s));
        Set<Long> warehouseScopedPoIds = goodsReceipts.findAll().stream()
                .filter(g -> scope.contains(g.getWarehouseId()))
                .map(GoodsReceipt::getPurchaseOrderId).collect(Collectors.toSet());
        List<FinanceReportDtos.ProcurementRow> rows = new ArrayList<>();
        for (PurchaseOrder po : purchaseOrders.findAll()) {
            if (statusFilter != null && po.getStatus() != statusFilter) continue;
            if (from != null && po.getOrderDate().isBefore(from)) continue;
            if (to != null && po.getOrderDate().isAfter(to)) continue;
            if (supplierId != null && !po.getSupplierId().equals(supplierId)) continue;
            if (warehouseId != null && !warehouseScopedPoIds.contains(po.getId())) continue;
            if (warehouseId == null && !permissions.hasGlobalScope() && !warehouseScopedPoIds.contains(po.getId())) continue;
            BigDecimal orderedQty = BigDecimal.ZERO; BigDecimal receivedQty = BigDecimal.ZERO; BigDecimal rejectedQty = BigDecimal.ZERO;
            BigDecimal orderedValue = BigDecimal.ZERO; BigDecimal receivedValue = BigDecimal.ZERO;
            for (PurchaseOrderLine l : po.getLines()) {
                orderedQty = orderedQty.add(nz(l.getOrderedQuantity()));
                receivedQty = receivedQty.add(nz(l.getReceivedQuantity()));
                orderedValue = orderedValue.add(money(l.getLineTotal()));
                receivedValue = receivedValue.add(money(nz(l.getReceivedQuantity()).multiply(nz(l.getUnitPrice()))));
            }
            rejectedQty = rejectedQtyForPo(po.getId(), scope);
            BigDecimal openCommitment = orderedValue.subtract(receivedValue);
            if (openCommitment.compareTo(BigDecimal.ZERO) < 0) openCommitment = BigDecimal.ZERO;
            if (po.getStatus() == PurchaseOrder.Status.CANCELLED || po.getStatus() == PurchaseOrder.Status.CLOSED || po.getStatus() == PurchaseOrder.Status.FULLY_RECEIVED) {
                openCommitment = BigDecimal.ZERO;
            }
            Supplier s = supplierMap.get(po.getSupplierId());
            rows.add(new FinanceReportDtos.ProcurementRow(s == null ? null : s.getBusinessName(), po.getPoNumber(),
                    po.getStatus().name(), po.getOrderDate(), orderedQty, receivedQty, rejectedQty, money(openCommitment), money(orderedValue)));
        }
        rows.sort(Comparator.comparing(FinanceReportDtos.ProcurementRow::orderDate, Comparator.nullsLast(Comparator.reverseOrder())));
        return envelope("procurement-summary", PROCUREMENT_DEF, map("from", from, "to", to, "supplierId", supplierId, "warehouseId", warehouseId, "status", statusFilter), rows,
                Map.of("orderedValue", sum(rows, FinanceReportDtos.ProcurementRow::orderedValue),
                        "openCommitmentValue", sum(rows, FinanceReportDtos.ProcurementRow::openCommitmentValue),
                        "rejectedQuantity", sum(rows, FinanceReportDtos.ProcurementRow::rejectedQuantity)));
    }

    @PreAuthorize("@permissions.has('inventory:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.InventoryPositionRow> inventoryPosition(Long warehouseId, Long productId, LocalDate asOf) {
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Warehouse> whMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<Long, Product> pMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<String, BigDecimal> onHand = new HashMap<>();
        for (StockBalance b : balances.findAll()) {
            if (!scope.contains(b.getWarehouseId())) continue;
            if (productId != null && !b.getProductId().equals(productId)) continue;
            onHand.merge(b.getWarehouseId() + ":" + b.getProductId(), nz(b.getQuantityOnHand()), BigDecimal::add);
        }
        // As-of adjustment: reverse movements after asOf date end.
        if (asOf != null) {
            OffsetDateTime end = asOf.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);
            for (StockMovement m : movements.findAll()) {
                if (!scope.contains(m.getWarehouseId())) continue;
                if (productId != null && !m.getProductId().equals(productId)) continue;
                if (m.getStatus() != StockMovement.Status.POSTED || m.getCreatedAt() == null || !m.getCreatedAt().isAfter(end)) continue;
                String key = m.getWarehouseId() + ":" + m.getProductId();
                onHand.merge(key, nz(m.getQuantityDelta()).negate(), BigDecimal::add);
            }
        }
        Map<String, BigDecimal[]> movementSums = new HashMap<>();
        OffsetDateTime fromTs = asOf == null ? null : asOf.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime toTs = asOf == null ? null : asOf.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC).minusNanos(1);
        for (StockMovement m : movements.findAll()) {
            if (!scope.contains(m.getWarehouseId()) || m.getStatus() != StockMovement.Status.POSTED) continue;
            if (productId != null && !m.getProductId().equals(productId)) continue;
            if (fromTs != null && (m.getCreatedAt() == null || m.getCreatedAt().isBefore(fromTs) || m.getCreatedAt().isAfter(toTs))) continue;
            String key = m.getWarehouseId() + ":" + m.getProductId();
            BigDecimal[] arr = movementSums.computeIfAbsent(key, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            if (nz(m.getQuantityDelta()).signum() >= 0) arr[0] = arr[0].add(nz(m.getQuantityDelta()));
            else arr[1] = arr[1].add(nz(m.getQuantityDelta()).abs());
        }
        List<FinanceReportDtos.InventoryPositionRow> rows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : onHand.entrySet()) {
            String[] parts = e.getKey().split(":");
            Long whId = Long.valueOf(parts[0]); Long pId = Long.valueOf(parts[1]);
            Warehouse w = whMap.get(whId); Product p = pMap.get(pId);
            BigDecimal[] mv = movementSums.getOrDefault(e.getKey(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal threshold = p == null || p.getLowStockThreshold() == null ? BigDecimal.ZERO : p.getLowStockThreshold();
            rows.add(new FinanceReportDtos.InventoryPositionRow(whId, w == null ? null : w.getCode(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    qty(e.getValue()), qty(mv[0]), qty(mv[1]), threshold, e.getValue().compareTo(threshold) <= 0));
        }
        rows.sort(Comparator.comparing(FinanceReportDtos.InventoryPositionRow::warehouseCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(FinanceReportDtos.InventoryPositionRow::productSku, Comparator.nullsLast(String::compareTo)));
        return envelope("inventory-position", INVENTORY_DEF, map("warehouseId", warehouseId, "productId", productId, "asOf", asOf), rows,
                Map.of("totalOnHandQuantity", sum(rows, FinanceReportDtos.InventoryPositionRow::onHandQuantity)));
    }

    @PreAuthorize("@permissions.has('inventory:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.InventoryValuationRow> inventoryValuation(Long warehouseId, Long productId, LocalDate asOf) {
        FinanceReportDtos.Envelope<FinanceReportDtos.InventoryPositionRow> position = inventoryPosition(warehouseId, productId, asOf);
        Map<Long, Map<Long, BigDecimal>> avgCost = weightedAverageReceiptCostByWarehouseProduct();
        List<FinanceReportDtos.InventoryValuationRow> rows = new ArrayList<>();
        BigDecimal totalValue = BigDecimal.ZERO;
        boolean hasUnvalued = false;
        for (FinanceReportDtos.InventoryPositionRow p : position.rows()) {
            BigDecimal unitCost = avgCost.getOrDefault(p.warehouseId(), Map.of()).get(p.productSku() == null ? -1L : -1L); // placeholder
            // lookup by productId not present in row; resolve via sku map
            unitCost = null;
        }
        // rebuild with product ids
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Warehouse> whMap = warehouses.findAll().stream().collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<Long, Product> pMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        Map<String, BigDecimal> onHand = new HashMap<>();
        for (StockBalance b : balances.findAll()) {
            if (!scope.contains(b.getWarehouseId())) continue;
            if (productId != null && !b.getProductId().equals(productId)) continue;
            onHand.merge(b.getWarehouseId() + ":" + b.getProductId(), nz(b.getQuantityOnHand()), BigDecimal::add);
        }
        if (asOf != null) {
            OffsetDateTime end = asOf.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);
            for (StockMovement m : movements.findAll()) {
                if (!scope.contains(m.getWarehouseId()) || m.getStatus() != StockMovement.Status.POSTED) continue;
                if (productId != null && !m.getProductId().equals(productId)) continue;
                if (m.getCreatedAt() == null || !m.getCreatedAt().isAfter(end)) continue;
                onHand.merge(m.getWarehouseId() + ":" + m.getProductId(), nz(m.getQuantityDelta()).negate(), BigDecimal::add);
            }
        }
        for (Map.Entry<String, BigDecimal> e : onHand.entrySet()) {
            String[] parts = e.getKey().split(":");
            Long whId = Long.valueOf(parts[0]); Long pId = Long.valueOf(parts[1]);
            Warehouse w = whMap.get(whId); Product p = pMap.get(pId);
            BigDecimal qtyOnHand = qty(e.getValue());
            BigDecimal unitCost2 = avgCost.getOrDefault(whId, Map.of()).get(pId);
            String status;
            String assumption;
            BigDecimal value = null;
            if (unitCost2 == null) {
                status = "UNVALUED_MISSING_COST";
                assumption = "No posted goods-receipt unit cost found for this warehouse/product; valuation excluded.";
                hasUnvalued = true;
            } else {
                status = "VALUED";
                assumption = "Weighted average of posted PO line unit prices from posted GRNs.";
                value = money(qtyOnHand.multiply(unitCost2));
                totalValue = totalValue.add(value);
            }
            rows.add(new FinanceReportDtos.InventoryValuationRow(whId, w == null ? null : w.getCode(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    qtyOnHand, unitCost2, value, COSTING_METHOD, status, assumption));
        }
        rows.sort(Comparator.comparing(FinanceReportDtos.InventoryValuationRow::warehouseCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(FinanceReportDtos.InventoryValuationRow::productSku, Comparator.nullsLast(String::compareTo)));
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("totalValuedAmount", money(totalValue));
        totals.put("containsUnvaluedItems", hasUnvalued);
        totals.put("costingMethod", COSTING_METHOD);
        return envelope("inventory-valuation", INVENTORY_DEF, map("warehouseId", warehouseId, "productId", productId, "asOf", asOf), rows, totals);
    }

    @PreAuthorize("@permissions.has('distribution:read') or @permissions.has('procurement:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.ReturnsRow> returnsSummary(LocalDate from, LocalDate to, Long warehouseId) {
        List<Long> scope = accessibleWarehouses(warehouseId);
        Map<Long, Product> pMap = products.findAll().stream().collect(Collectors.toMap(Product::getId, p -> p));
        List<FinanceReportDtos.ReturnsRow> rows = new ArrayList<>();
        // customer returns
        if (permissions.has("distribution:read")) {
            for (ReturnCase rc : returnCases.findAll()) {
                if (!scope.contains(rc.getWarehouseId())) continue;
                LocalDate d = rc.getCreatedAt() == null ? null : rc.getCreatedAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
                if (from != null && (d == null || d.isBefore(from))) continue;
                if (to != null && (d == null || d.isAfter(to))) continue;
                rc.getLines().forEach(line -> {
                    Product p = pMap.get(line.getProductId());
                    rows.add(new FinanceReportDtos.ReturnsRow("CUSTOMER_RETURN", rc.getReturnNumber(), rc.getStatus().name(), d,
                            p == null ? null : p.getSku(), nz(line.getApprovedRestockQuantity()).signum() > 0 ? line.getApprovedRestockQuantity() : line.getRequestedQuantity(),
                            null, rc.getReason()));
                });
            }
        }
        // supplier rejections from posted GRNs
        if (permissions.has("procurement:read")) {
            for (GoodsReceipt grn : goodsReceipts.findAll()) {
                if (!scope.contains(grn.getWarehouseId()) || grn.getStatus() != GoodsReceipt.Status.POSTED) continue;
                LocalDate d = grn.getReceivedAt() == null ? null : grn.getReceivedAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
                if (from != null && (d == null || d.isBefore(from))) continue;
                if (to != null && (d == null || d.isAfter(to))) continue;
                for (GoodsReceiptLine line : grn.getLines()) {
                    if (nz(line.getRejectedQuantity()).compareTo(BigDecimal.ZERO) <= 0) continue;
                    Product p = pMap.get(line.getProductId());
                    rows.add(new FinanceReportDtos.ReturnsRow("SUPPLIER_REJECTION", grn.getGrnNumber(), grn.getStatus().name(), d,
                            p == null ? null : p.getSku(), nz(line.getRejectedQuantity()), null, line.getRejectionReason()));
                }
            }
        }
        rows.sort(Comparator.comparing(FinanceReportDtos.ReturnsRow::date, Comparator.nullsLast(Comparator.reverseOrder())));
        return envelope("returns-summary", RETURNS_DEF, map("from", from, "to", to, "warehouseId", warehouseId), rows,
                Map.of("rowCount", rows.size()));
    }

    @PreAuthorize("@permissions.has('distribution:read') or @permissions.has('finance:read')")
    public FinanceReportDtos.Envelope<FinanceReportDtos.DistributionRow> distributionSummary(LocalDate from, LocalDate to, Long warehouseId) {
        List<Long> scope = accessibleWarehouses(warehouseId);
        List<FinanceReportDtos.DistributionRow> rows = new ArrayList<>();
        for (Consignment c : consignments.findAll()) {
            if (!scope.contains(c.getWarehouseId())) continue;
            LocalDate d = c.getDispatchedAt() == null ? c.getCreatedAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate()
                    : c.getDispatchedAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
            if (from != null && d.isBefore(from)) continue;
            if (to != null && d.isAfter(to)) continue;
            BigDecimal dispatched = c.getLines().stream().map(l -> nz(l.getDispatchedQuantity())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal delivered = c.getLines().stream().map(l -> nz(l.getDeliveredQuantity())).reduce(BigDecimal.ZERO, BigDecimal::add);
            String outcome = c.getStatus().name();
            rows.add(new FinanceReportDtos.DistributionRow(c.getConsignmentNumber(), c.getStatus().name(), d,
                    c.getDestinationAddress(), qty(dispatched), qty(delivered), outcome));
        }
        rows.sort(Comparator.comparing(FinanceReportDtos.DistributionRow::dispatchDate, Comparator.nullsLast(Comparator.reverseOrder())));
        long dispatchedCount = rows.stream().filter(r -> List.of("DISPATCHED","IN_TRANSIT","PARTIALLY_DELIVERED","DELIVERED","FAILED","CLOSED").contains(r.status())).count();
        long deliveredCount = rows.stream().filter(r -> "DELIVERED".equals(r.status())).count();
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("consignmentCount", rows.size());
        totals.put("deliveredCount", deliveredCount);
        totals.put("dispatchBaseCount", dispatchedCount);
        totals.put("deliverySuccessRatePercent", dispatchedCount == 0 ? null : BigDecimal.valueOf(deliveredCount * 100).divide(BigDecimal.valueOf(dispatchedCount), 2, RoundingMode.HALF_UP));
        return envelope("distribution-summary", DISTRIBUTION_DEF, map("from", from, "to", to, "warehouseId", warehouseId), rows, totals);
    }

    @PreAuthorize("isAuthenticated()")
    public FinanceReportDtos.DashboardResponse dashboard(LocalDate from, LocalDate to, Long warehouseId) {
        List<Long> scope = accessibleWarehouses(warehouseId);
        List<FinanceReportDtos.DashboardKpi> kpis = new ArrayList<>();
        Map<String, Object> sections = new LinkedHashMap<>();
        sections.put("assumptions", Map.of(
                "sales", SALES_KPI_DEF,
                "inventory", INVENTORY_DEF,
                "procurement", PROCUREMENT_DEF,
                "distribution", DISTRIBUTION_DEF,
                "balances", "Customer/supplier balances are not published as authoritative because complete settlement/charge ledgers are not in approved scope."));

        if (permissions.has("sales:read")) {
            var sales = salesSummary(from, to, null, null, warehouseId, null);
            sections.put("sales", sales.totals());
            kpis.add(new FinanceReportDtos.DashboardKpi("grossSalesValue", "Gross sales (operational)", sales.totals().get("grossSalesValue"), SALES_KPI_DEF));
            kpis.add(new FinanceReportDtos.DashboardKpi("netSalesValue", "Net sales (operational)", sales.totals().get("netSalesValue"), SALES_KPI_DEF));
        }
        if (permissions.has("procurement:read")) {
            var proc = procurementSummary(from, to, null, warehouseId, null);
            sections.put("procurement", proc.totals());
            kpis.add(new FinanceReportDtos.DashboardKpi("openPurchaseCommitment", "Open purchase commitment", proc.totals().get("openCommitmentValue"), PROCUREMENT_DEF));
        }
        if (permissions.has("inventory:read")) {
            var inv = inventoryPosition(warehouseId, null, to);
            var val = inventoryValuation(warehouseId, null, to);
            sections.put("inventory", Map.of("totalOnHandQuantity", inv.totals().get("totalOnHandQuantity"), "valuation", val.totals()));
            kpis.add(new FinanceReportDtos.DashboardKpi("inventoryOnHandQty", "Stock on hand (qty)", inv.totals().get("totalOnHandQuantity"), INVENTORY_DEF));
            kpis.add(new FinanceReportDtos.DashboardKpi("inventoryValuedAmount", "Inventory valuation (approved method)", val.totals().get("totalValuedAmount"), INVENTORY_DEF));
        }
        if (permissions.has("distribution:read")) {
            var dist = distributionSummary(from, to, warehouseId);
            sections.put("distribution", dist.totals());
            kpis.add(new FinanceReportDtos.DashboardKpi("deliverySuccessRatePercent", "Delivery success rate", dist.totals().get("deliverySuccessRatePercent"), DISTRIBUTION_DEF));
        }
        if (permissions.has("finance:read")) {
            sections.put("financeBoundary", Map.of("statutory", false, "label", ReportExportService.NON_STATUTORY_LABEL,
                    "balanceReporting", "NOT_AVAILABLE_REQUIRES_APPROVED_SETTLEMENT_SCOPE"));
        }
        FinanceReportDtos.ReportMeta meta = meta("management-dashboard", "Role-scoped operational KPIs. " + SALES_KPI_DEF, map("from", from, "to", to, "warehouseId", warehouseId));
        return new FinanceReportDtos.DashboardResponse(meta, kpis, sections);
    }

    // ---- helpers ----
    private FinanceReportDtos.ReportMeta meta(String name, String definition, Map<String, Object> filters) {
        return new FinanceReportDtos.ReportMeta(name, OffsetDateTime.now(ZoneOffset.UTC), localization.getTimezone(),
                localization.getCurrency(), true, ReportExportService.NON_STATUTORY_LABEL, definition, filters);
    }

    private <T> FinanceReportDtos.Envelope<T> envelope(String name, String definition, Map<String, Object> filters, List<T> rows, Map<String, Object> totals) {
        return new FinanceReportDtos.Envelope<>(meta(name, definition, filters), rows, totals);
    }

    private List<Long> accessibleWarehouses(Long requested) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (requested != null && !accessible.contains(requested)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        return accessible;
    }

    private SalesOrder.Status parseSalesStatus(String status) {
        if (status == null || status.isBlank()) return null;
        return SalesOrder.Status.valueOf(status.trim().toUpperCase());
    }
    private PurchaseOrder.Status parsePoStatus(String status) {
        if (status == null || status.isBlank()) return null;
        return PurchaseOrder.Status.valueOf(status.trim().toUpperCase());
    }

    private Map<Long, String> userNameMap() {
        return users.findAll().stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getUsername(), (a,b)->a));
    }

    private Map<Long, BigDecimal> returnQtyBySalesOrderLine() {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (ReturnCase rc : returnCases.findAll()) {
            if (rc.getStatus() == ReturnCase.Status.REJECTED) continue;
            rc.getLines().forEach(l -> {
                if (l.getSalesOrderLineId() == null) return;
                BigDecimal qty = nz(l.getApprovedRestockQuantity()).signum() > 0 ? nz(l.getApprovedRestockQuantity())
                        : (nz(l.getInspectedQuantity()).signum() > 0 ? nz(l.getInspectedQuantity()) : nz(l.getRequestedQuantity()));
                out.merge(l.getSalesOrderLineId(), qty, BigDecimal::add);
            });
        }
        return out;
    }

    private BigDecimal rejectedQtyForPo(Long poId, List<Long> scope) {
        BigDecimal sum = BigDecimal.ZERO;
        for (GoodsReceipt grn : goodsReceipts.findAll()) {
            if (!Objects.equals(grn.getPurchaseOrderId(), poId)) continue;
            if (!scope.contains(grn.getWarehouseId())) continue;
            if (grn.getStatus() != GoodsReceipt.Status.POSTED) continue;
            for (GoodsReceiptLine l : grn.getLines()) sum = sum.add(nz(l.getRejectedQuantity()));
        }
        return qty(sum);
    }

    private Map<Long, Map<Long, BigDecimal>> weightedAverageReceiptCostByWarehouseProduct() {
        // warehouseId -> productId -> avg cost
        Map<Long, Map<Long, BigDecimal[]>> accum = new HashMap<>(); // [qty, value]
        // Build PO line price lookup
        Map<Long, PurchaseOrderLine> poLines = new HashMap<>();
        for (PurchaseOrder po : purchaseOrders.findAll()) {
            for (PurchaseOrderLine l : po.getLines()) poLines.put(l.getId(), l);
        }
        for (GoodsReceipt grn : goodsReceipts.findAll()) {
            if (grn.getStatus() != GoodsReceipt.Status.POSTED) continue;
            for (GoodsReceiptLine l : grn.getLines()) {
                PurchaseOrderLine pol = poLines.get(l.getPurchaseOrderLineId());
                if (pol == null || pol.getUnitPrice() == null) continue;
                BigDecimal qty = nz(l.getBaseQuantity()).signum() != 0 ? nz(l.getBaseQuantity()) : nz(l.getAcceptedQuantity());
                if (qty.compareTo(BigDecimal.ZERO) <= 0) continue;
                BigDecimal value = qty.multiply(pol.getUnitPrice());
                accum.computeIfAbsent(grn.getWarehouseId(), k -> new HashMap<>())
                        .compute(l.getProductId(), (k, arr) -> {
                            if (arr == null) return new BigDecimal[]{qty, value};
                            arr[0] = arr[0].add(qty); arr[1] = arr[1].add(value); return arr;
                        });
            }
        }
        Map<Long, Map<Long, BigDecimal>> out = new HashMap<>();
        for (var wh : accum.entrySet()) {
            Map<Long, BigDecimal> m = new HashMap<>();
            for (var p : wh.getValue().entrySet()) {
                BigDecimal qty = p.getValue()[0]; BigDecimal val = p.getValue()[1];
                if (qty.compareTo(BigDecimal.ZERO) > 0) m.put(p.getKey(), val.divide(qty, 4, RoundingMode.HALF_UP));
            }
            out.put(wh.getKey(), m);
        }
        return out;
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return nz(v).setScale(4, RoundingMode.HALF_UP); }
    private static BigDecimal qty(BigDecimal v) { return nz(v).stripTrailingZeros(); }
    private static <T> BigDecimal sum(List<T> rows, java.util.function.Function<T, BigDecimal> fn) {
        return money(rows.stream().map(fn).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
}
