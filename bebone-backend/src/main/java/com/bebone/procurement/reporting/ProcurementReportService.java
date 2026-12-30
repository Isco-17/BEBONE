package com.bebone.procurement.reporting;

import com.bebone.procurement.goodsreceipt.GoodsReceipt;
import com.bebone.procurement.goodsreceipt.GoodsReceiptDtos;
import com.bebone.procurement.goodsreceipt.GoodsReceiptLine;
import com.bebone.procurement.goodsreceipt.GoodsReceiptRepository;
import com.bebone.procurement.goodsreceipt.GoodsReceiptService;
import com.bebone.procurement.purchaseorder.*;
import com.bebone.supplier.Supplier;
import com.bebone.supplier.SupplierRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProcurementReportService {
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderService poService;
    private final GoodsReceiptRepository receipts;
    private final GoodsReceiptService grnService;
    private final SupplierRepository suppliers;

    public ProcurementReportService(PurchaseOrderRepository orders, PurchaseOrderService poService,
                                    GoodsReceiptRepository receipts, GoodsReceiptService grnService,
                                    SupplierRepository suppliers) {
        this.orders = orders; this.poService = poService; this.receipts = receipts; this.grnService = grnService; this.suppliers = suppliers;
    }

    public record OpenPoLine(Long poId, String poNumber, String supplierName, PurchaseOrder.Status status,
                             LocalDate orderDate, LocalDate expectedDeliveryDate,
                             Long productId, BigDecimal orderedQuantity,
                             BigDecimal receivedQuantity, BigDecimal outstandingQuantity) {}

    public record SupplierHistoryRow(Long supplierId, String supplierCode, String supplierName,
                                     long purchaseOrderCount, BigDecimal totalOrderedAmount,
                                     long goodsReceiptCount, BigDecimal totalReceivedValue) {}

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<PurchaseOrderDtos.PurchaseOrderResponse> openOrders() {
        return orders.findAll().stream()
                .filter(po -> po.getStatus() == PurchaseOrder.Status.APPROVED || po.getStatus() == PurchaseOrder.Status.ISSUED
                        || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED)
                .sorted(Comparator.comparing(PurchaseOrder::getOrderDate).reversed())
                .map(poService::toResponse).toList();
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<PurchaseOrderDtos.PurchaseOrderResponse> overdueDeliveries() {
        return orders.findOverdue(LocalDate.now()).stream().map(poService::toResponse).toList();
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<SupplierHistoryRow> supplierHistory(Long supplierId) {
        List<Supplier> supplierList = supplierId == null ? suppliers.findAll() : suppliers.findById(supplierId).map(List::of).orElse(List.of());
        Map<Long, List<PurchaseOrder>> ordersBySupplier = orders.findAll().stream()
                .collect(Collectors.groupingBy(PurchaseOrder::getSupplierId));
        Map<Long, PurchaseOrder> orderById = orders.findAll().stream()
                .collect(Collectors.toMap(PurchaseOrder::getId, po -> po, (a, b) -> a));
        Map<Long, Map<Long, BigDecimal>> unitPricesByPo = orderById.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getLines().stream()
                        .collect(Collectors.toMap(PurchaseOrderLine::getId, PurchaseOrderLine::getUnitPrice, (a, b) -> a))));
        Map<Long, List<GoodsReceipt>> receiptsByPo = receipts.findAll().stream()
                .collect(Collectors.groupingBy(GoodsReceipt::getPurchaseOrderId));
        List<SupplierHistoryRow> rows = new ArrayList<>();
        for (Supplier s : supplierList) {
            List<PurchaseOrder> pos = ordersBySupplier.getOrDefault(s.getId(), List.of());
            long grnCount = pos.stream().mapToLong(po -> receiptsByPo.getOrDefault(po.getId(), List.of()).size()).sum();
            BigDecimal total = pos.stream().map(PurchaseOrder::getTotalAmount)
                    .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal receivedValue = BigDecimal.ZERO;
            for (PurchaseOrder po : pos) {
                Map<Long, BigDecimal> prices = unitPricesByPo.getOrDefault(po.getId(), Map.of());
                for (GoodsReceipt grn : receiptsByPo.getOrDefault(po.getId(), List.of())) {
                    if (grn.getStatus() != GoodsReceipt.Status.POSTED) continue;
                    for (GoodsReceiptLine line : grn.getLines()) {
                        BigDecimal qty = line.getBaseQuantity();
                        BigDecimal price = prices.get(line.getPurchaseOrderLineId());
                        if (qty != null && price != null) receivedValue = receivedValue.add(qty.multiply(price));
                    }
                }
            }
            rows.add(new SupplierHistoryRow(s.getId(), s.getSupplierCode(), s.getBusinessName(),
                    pos.size(), total, grnCount, receivedValue));
        }
        rows.sort(Comparator.comparing(SupplierHistoryRow::supplierCode));
        return rows;
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<GoodsReceiptDtos.GoodsReceiptResponse> receiptSummary(Long purchaseOrderId, Long warehouseId) {
        return receipts.findAll().stream()
                .filter(g -> purchaseOrderId == null || g.getPurchaseOrderId().equals(purchaseOrderId))
                .filter(g -> warehouseId == null || g.getWarehouseId().equals(warehouseId))
                .filter(g -> grnService.canViewWarehouse(g.getWarehouseId()))
                .sorted(Comparator.comparing(GoodsReceipt::getReceivedAt).reversed())
                .map(grnService::toResponse).toList();
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<OpenPoLine> outstandingQuantities(Long purchaseOrderId) {
        return orders.findAll().stream()
                .filter(po -> purchaseOrderId == null || po.getId().equals(purchaseOrderId))
                .filter(po -> po.getStatus() == PurchaseOrder.Status.ISSUED || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED
                        || po.getStatus() == PurchaseOrder.Status.APPROVED)
                .flatMap(po -> {
                    Supplier s = suppliers.findById(po.getSupplierId()).orElse(null);
                    return po.getLines().stream()
                            .filter(l -> l.outstandingQuantity().compareTo(BigDecimal.ZERO) > 0)
                            .map(l -> new OpenPoLine(po.getId(), po.getPoNumber(), s == null ? null : s.getBusinessName(),
                                    po.getStatus(), po.getOrderDate(), po.getExpectedDeliveryDate(),
                                    l.getProductId(), l.getOrderedQuantity(), l.getReceivedQuantity(), l.outstandingQuantity()));
                })
                .sorted(Comparator.comparing(OpenPoLine::poNumber))
                .toList();
    }
}
