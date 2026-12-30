package com.bebone.procurement.reporting;

import com.bebone.procurement.goodsreceipt.GoodsReceiptDtos;
import com.bebone.procurement.purchaseorder.PurchaseOrderDtos;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/procurement")
@Tag(name = "Procurement Reports", description = "Procurement visibility and control reports")
public class ProcurementReportController {
    private final ProcurementReportService service;
    public ProcurementReportController(ProcurementReportService service) { this.service = service; }

    @GetMapping("/open-orders")
    @Operation(summary = "Open purchase orders (permission: procurement:read)")
    public List<PurchaseOrderDtos.PurchaseOrderResponse> openOrders() { return service.openOrders(); }

    @GetMapping("/overdue-deliveries")
    @Operation(summary = "Overdue deliveries (permission: procurement:read)")
    public List<PurchaseOrderDtos.PurchaseOrderResponse> overdueDeliveries() { return service.overdueDeliveries(); }

    @GetMapping("/supplier-history")
    @Operation(summary = "Supplier purchase/receipt history (permission: procurement:read)")
    public List<ProcurementReportService.SupplierHistoryRow> supplierHistory(@RequestParam(required = false) Long supplierId) {
        return service.supplierHistory(supplierId);
    }

    @GetMapping("/receipts")
    @Operation(summary = "Goods receipt summary (permission: procurement:read)")
    public List<GoodsReceiptDtos.GoodsReceiptResponse> receipts(@RequestParam(required = false) Long purchaseOrderId,
            @RequestParam(required = false) Long warehouseId) { return service.receiptSummary(purchaseOrderId, warehouseId); }

    @GetMapping("/outstanding-quantities")
    @Operation(summary = "Outstanding PO quantities (permission: procurement:read)")
    public List<ProcurementReportService.OpenPoLine> outstanding(@RequestParam(required = false) Long purchaseOrderId) {
        return service.outstandingQuantities(purchaseOrderId);
    }
}
