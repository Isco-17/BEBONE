package com.bebone.reporting;

import com.bebone.audit.AuditEvent;
import com.bebone.audit.AuditEventRepository;
import com.bebone.common.ForbiddenException;
import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentRepository;
import com.bebone.distribution.delivery.DeliveryAttempt;
import com.bebone.distribution.delivery.DeliveryAttemptRepository;
import com.bebone.distribution.returns.ReturnCase;
import com.bebone.distribution.returns.ReturnCaseRepository;
import com.bebone.finance.FinanceService;
import com.bebone.finance.Invoice;
import com.bebone.finance.InvoiceRepository;
import com.bebone.finance.PaymentReference;
import com.bebone.finance.PaymentReferenceRepository;
import com.bebone.inventory.*;
import com.bebone.procurement.goodsreceipt.GoodsReceipt;
import com.bebone.procurement.goodsreceipt.GoodsReceiptRepository;
import com.bebone.procurement.purchaseorder.PurchaseOrder;
import com.bebone.procurement.purchaseorder.PurchaseOrderRepository;
import com.bebone.sales.order.SalesOrder;
import com.bebone.sales.order.SalesOrderRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class OperationalDashboardService {
    private final PermissionGuard permissions;
    private final LocalizationProperties localization;
    private final FinanceService finance;
    private final StockBalanceRepository balances;
    private final WarehouseStockThresholdRepository thresholds;
    private final StockCountRepository stockCounts;
    private final StockMovementRepository movements;
    private final StockTransferRepository transfers;
    private final PurchaseOrderRepository purchaseOrders;
    private final GoodsReceiptRepository goodsReceipts;
    private final SalesOrderRepository salesOrders;
    private final ConsignmentRepository consignments;
    private final DeliveryAttemptRepository deliveryAttempts;
    private final ReturnCaseRepository returnCases;
    private final InvoiceRepository invoices;
    private final PaymentReferenceRepository payments;
    private final AuditEventRepository auditEvents;

    public OperationalDashboardService(PermissionGuard permissions, LocalizationProperties localization,
                                       FinanceService finance, StockBalanceRepository balances,
                                       WarehouseStockThresholdRepository thresholds,
                                       StockCountRepository stockCounts, StockMovementRepository movements,
                                       StockTransferRepository transfers,
                                       PurchaseOrderRepository purchaseOrders,
                                       GoodsReceiptRepository goodsReceipts,
                                       SalesOrderRepository salesOrders,
                                       ConsignmentRepository consignments,
                                       DeliveryAttemptRepository deliveryAttempts,
                                       ReturnCaseRepository returnCases,
                                       InvoiceRepository invoices,
                                       PaymentReferenceRepository payments,
                                       AuditEventRepository auditEvents) {
        this.permissions = permissions;
        this.localization = localization;
        this.finance = finance;
        this.balances = balances;
        this.thresholds = thresholds;
        this.stockCounts = stockCounts;
        this.movements = movements;
        this.transfers = transfers;
        this.purchaseOrders = purchaseOrders;
        this.goodsReceipts = goodsReceipts;
        this.salesOrders = salesOrders;
        this.consignments = consignments;
        this.deliveryAttempts = deliveryAttempts;
        this.returnCases = returnCases;
        this.invoices = invoices;
        this.payments = payments;
        this.auditEvents = auditEvents;
    }

    @PreAuthorize("isAuthenticated()")
    public OperationalDashboardDtos.DashboardResponse dashboard(LocalDate from, LocalDate to, Long warehouseId) {
        List<Long> scope = accessibleWarehouses(warehouseId);
        OffsetDateTime fromTs = from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
        OffsetDateTime toTs = to == null ? null : to.atTime(LocalTime.MAX).atZone(ZoneOffset.UTC).toOffsetDateTime();
        Map<String, Object> sections = new LinkedHashMap<>();
        Map<String, Object> kpis = new LinkedHashMap<>();

        List<StockMovement> scopedMovements = movements.findAll().stream()
                .filter(m -> scope.contains(m.getWarehouseId()))
                .filter(m -> inRange(m.getCreatedAt(), fromTs, toTs))
                .toList();
        List<StockCount> scopedCounts = stockCounts.findAll().stream()
                .filter(c -> scope.contains(c.getWarehouseId()))
                .filter(c -> inRange(c.getPostedAt() == null ? c.getCountDate() : c.getPostedAt(), fromTs, toTs))
                .toList();
        List<SalesOrder> scopedOrders = salesOrders.findAll().stream()
                .filter(o -> scope.contains(o.getWarehouseId()))
                .filter(o -> from == null || !o.getOrderDate().isBefore(from))
                .filter(o -> to == null || !o.getOrderDate().isAfter(to))
                .toList();
        List<AuditEvent> allAudits = auditEvents.findAll();
        Set<String> postedMovementAudits = allAudits.stream()
                .filter(e -> "STOCK_MOVEMENT_POSTED".equals(e.getAction())
                        && "STOCK_MOVEMENT".equals(e.getEntityType()))
                .map(AuditEvent::getEntityId)
                .collect(Collectors.toSet());

        if (permissions.has("inventory:read")) {
            Map<String, BigDecimal> thresholdMap = thresholds.findAll().stream().collect(Collectors.toMap(
                    t -> t.getWarehouseId() + ":" + t.getProductId(), WarehouseStockThreshold::getLowStockThreshold));
            Map<String, BigDecimal> onHand = new HashMap<>();
            for (StockBalance balance : balances.findAll()) {
                if (!scope.contains(balance.getWarehouseId())) continue;
                onHand.merge(balance.getWarehouseId() + ":" + balance.getProductId(),
                        balance.getQuantityOnHand(), BigDecimal::add);
            }
            long lowStock = onHand.entrySet().stream()
                    .filter(e -> e.getValue().compareTo(thresholdMap.getOrDefault(e.getKey(), BigDecimal.ZERO)) <= 0)
                    .count();
            BigDecimal totalOnHand = onHand.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            sections.put("inventory", Map.of(
                    "balanceRows", onHand.size(),
                    "totalOnHand", totalOnHand,
                    "lowStockRows", lowStock,
                    "postedStockCounts", scopedCounts.stream().filter(c -> c.getStatus() == StockCount.Status.POSTED).count(),
                    "openStockTransfers", transfers.findAll().stream()
                            .filter(t -> scope.contains(t.getSourceWarehouseId()) || scope.contains(t.getDestinationWarehouseId()))
                            .filter(t -> t.getStatus() == StockTransfer.Status.DRAFT
                                    || t.getStatus() == StockTransfer.Status.PENDING_APPROVAL
                                    || t.getStatus() == StockTransfer.Status.APPROVED)
                            .count(),
                    "postedMovements", scopedMovements.stream().filter(m -> m.getStatus() == StockMovement.Status.POSTED).count()
            ));
        }
        if (permissions.has("procurement:read")) {
            List<PurchaseOrder> pos = purchaseOrders.findAll().stream()
                    .filter(po -> inRange(po.getOrderDate(), from, to)).toList();
            List<GoodsReceipt> grns = goodsReceipts.findAll().stream()
                    .filter(g -> scope.contains(g.getWarehouseId()))
                    .filter(g -> inRange(g.getReceivedAt(), fromTs, toTs)).toList();
            sections.put("procurement", Map.of(
                    "openPurchaseOrders", pos.stream().filter(po -> po.getStatus() == PurchaseOrder.Status.APPROVED
                            || po.getStatus() == PurchaseOrder.Status.ISSUED
                            || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED).count(),
                    "overduePurchaseOrders", pos.stream().filter(po -> po.getExpectedDeliveryDate() != null
                            && po.getExpectedDeliveryDate().isBefore(LocalDate.now(ZoneOffset.UTC))
                            && po.getStatus() != PurchaseOrder.Status.FULLY_RECEIVED
                            && po.getStatus() != PurchaseOrder.Status.CLOSED
                            && po.getStatus() != PurchaseOrder.Status.CANCELLED).count(),
                    "postedGoodsReceipts", grns.stream().filter(g -> g.getStatus() == GoodsReceipt.Status.POSTED).count(),
                    "openGoodsReceipts", grns.stream().filter(g -> g.getStatus() == GoodsReceipt.Status.DRAFT
                            || g.getStatus() == GoodsReceipt.Status.SUBMITTED).count()
            ));
        }
        if (permissions.has("sales:read")) {
            sections.put("sales", Map.of(
                    "orderCount", scopedOrders.size(),
                    "draftOrSubmitted", scopedOrders.stream().filter(o -> o.getStatus() == SalesOrder.Status.DRAFT
                            || o.getStatus() == SalesOrder.Status.SUBMITTED).count(),
                    "approved", scopedOrders.stream().filter(o -> o.getStatus() == SalesOrder.Status.APPROVED
                            || o.getStatus() == SalesOrder.Status.PARTIALLY_FULFILLED).count(),
                    "fulfilledOrClosed", scopedOrders.stream().filter(o -> o.getStatus() == SalesOrder.Status.FULFILLED
                            || o.getStatus() == SalesOrder.Status.CLOSED).count(),
                    "grossOrderTotal", scopedOrders.stream().map(SalesOrder::getGrandTotal)
                            .reduce(BigDecimal.ZERO, BigDecimal::add),
                    "nonStatutory", true
            ));
        }
        if (permissions.has("distribution:read")) {
            Set<Long> consignmentIds = consignments.findAll().stream()
                    .filter(c -> scope.contains(c.getWarehouseId()))
                    .map(Consignment::getId).collect(Collectors.toSet());
            sections.put("distribution", Map.of(
                    "consignmentCount", consignmentIds.size(),
                    "inTransitOrPartiallyDelivered", consignments.findAll().stream()
                            .filter(c -> consignmentIds.contains(c.getId()))
                            .filter(c -> c.getStatus() == Consignment.Status.DISPATCHED
                                    || c.getStatus() == Consignment.Status.IN_TRANSIT
                                    || c.getStatus() == Consignment.Status.PARTIALLY_DELIVERED).count(),
                    "delivered", consignments.findAll().stream()
                            .filter(c -> consignmentIds.contains(c.getId()))
                            .filter(c -> c.getStatus() == Consignment.Status.DELIVERED).count(),
                    "deliveryAttempts", deliveryAttempts.findAll().stream()
                            .filter(a -> consignmentIds.contains(a.getConsignmentId()))
                            .filter(a -> inRange(a.getAttemptedAt(), fromTs, toTs)).count(),
                    "openReturnCases", returnCases.findAll().stream()
                            .filter(r -> scope.contains(r.getWarehouseId()))
                            .filter(r -> r.getStatus() != ReturnCase.Status.CLOSED
                                    && r.getStatus() != ReturnCase.Status.REJECTED).count()
            ));
        }
        if (permissions.has("finance:read")) {
            Map<Long, Invoice> invoiceMap = invoices.findAll().stream().collect(Collectors.toMap(Invoice::getId, i -> i));
            Map<Long, SalesOrder> orderMap = salesOrders.findAll().stream().collect(Collectors.toMap(SalesOrder::getId, o -> o));
            List<Invoice> scopedInvoices = invoices.findAll().stream()
                    .filter(i -> scope.contains(orderMap.get(i.getSalesOrderId()).getWarehouseId()))
                    .toList();
            List<PaymentReference> scopedPayments = payments.findAll().stream()
                    .filter(p -> p.getInvoiceId() == null
                            ? permissions.hasGlobalScope()
                            : scopedInvoices.stream().anyMatch(i -> i.getId().equals(p.getInvoiceId())))
                    .toList();
            sections.put("finance", Map.of(
                    "invoiceCount", scopedInvoices.size(),
                    "paymentReferenceCount", scopedPayments.size(),
                    "unreconciledPayments", scopedPayments.stream()
                            .filter(p -> p.getReconciliationStatus() == PaymentReference.ReconciliationStatus.UNRECONCILED).count(),
                    "boundary", Map.of(
                            "statutory", false,
                            "reconciliationEnabled", finance.boundary().reconciliationEnabled(),
                            "label", ReportExportService.NON_STATUTORY_LABEL
                    )
            ));
        }
        if (permissions.has("audit:read")) {
            sections.put("audit", Map.of(
                    "totalEvents", allAudits.size(),
                    "exportEvents", allAudits.stream().filter(e -> "REPORT_EXPORT".equals(e.getAction())).count(),
                    "criticalActionEvents", allAudits.stream().filter(e -> e.getAction().endsWith("_POSTED")
                            || e.getAction().endsWith("_APPROVED") || e.getAction().endsWith("_REVERSED")).count()
            ));
        }

        List<StockMovement> postedMovements = scopedMovements.stream()
                .filter(m -> m.getStatus() == StockMovement.Status.POSTED).toList();
        kpis.put("stockVariancePercent", stockVariancePercent(scopedCounts));
        kpis.put("movementTraceabilityPercent", percent(
                postedMovements.stream().filter(OperationalDashboardService::traceable).count(), postedMovements.size()));
        kpis.put("statusVisibilityPercent", percent(
                scopedOrders.stream().filter(OperationalDashboardService::statusVisible).count(), scopedOrders.size()));
        kpis.put("criticalActionAuditCoveragePercent", percent(
                postedMovements.stream().filter(m -> postedMovementAudits.contains(m.getReference())).count(),
                postedMovements.size()));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        List<String> granted = auth != null && auth.getPrincipal() instanceof BeboneUserDetails user
                ? List.copyOf(user.permissions()) : List.of();
        return new OperationalDashboardDtos.DashboardResponse(
                OffsetDateTime.now(ZoneOffset.UTC).toString(), localization.getTimezone(),
                localization.getCurrency(), localization.getDateFormat(), localization.getLocale(),
                true, ReportExportService.NON_STATUTORY_LABEL, from, to, scope, granted, kpis, sections);
    }

    private BigDecimal stockVariancePercent(List<StockCount> counts) {
        BigDecimal expected = BigDecimal.ZERO;
        BigDecimal absoluteVariance = BigDecimal.ZERO;
        for (StockCount count : counts) {
            if (count.getStatus() != StockCount.Status.POSTED) continue;
            for (StockCountLine line : count.getLines()) {
                expected = expected.add(line.getExpectedQuantity());
                absoluteVariance = absoluteVariance.add(line.getVarianceQuantity().abs());
            }
        }
        if (expected.compareTo(BigDecimal.ZERO) == 0) return null;
        return absoluteVariance.multiply(BigDecimal.valueOf(100))
                .divide(expected, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(long numerator, int denominator) {
        if (denominator == 0) return null;
        return BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private static boolean traceable(StockMovement movement) {
        return notBlank(movement.getReference()) && notBlank(movement.getSourceReference())
                && notBlank(movement.getReason()) && movement.getCreatedBy() != null
                && movement.getCreatedAt() != null;
    }

    private static boolean statusVisible(SalesOrder order) {
        return switch (order.getStatus()) {
            case DRAFT, SUBMITTED, RETURNED -> true;
            case APPROVED, PARTIALLY_FULFILLED, FULFILLED, CLOSED ->
                    order.getApprovedAt() != null && order.getApprovedBy() != null;
            case REJECTED, CANCELLED -> order.getCancelledAt() != null || order.getUpdatedAt() != null;
        };
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean inRange(OffsetDateTime timestamp, OffsetDateTime from, OffsetDateTime to) {
        return (from == null || (timestamp != null && !timestamp.isBefore(from)))
                && (to == null || (timestamp != null && !timestamp.isAfter(to)));
    }

    private static boolean inRange(LocalDate date, LocalDate from, LocalDate to) {
        return (from == null || (date != null && !date.isBefore(from)))
                && (to == null || (date != null && !date.isAfter(to)));
    }

    private List<Long> accessibleWarehouses(Long requested) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (requested != null && !accessible.contains(requested)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        return accessible;
    }
}
