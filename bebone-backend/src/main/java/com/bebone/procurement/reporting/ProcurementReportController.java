package com.bebone.procurement.reporting;

import com.bebone.reporting.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports/procurement")
@Tag(name = "Procurement Reports", description = "Procurement visibility and control reports; totals are non-statutory operational figures")
public class ProcurementReportController {
    private final ProcurementReportService service;
    private final ReportExportService exporter;

    public ProcurementReportController(ProcurementReportService service, ReportExportService exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping("/open-orders")
    @Operation(summary = "Open purchase orders; format=csv|xlsx (permission: procurement:read)")
    public ResponseEntity<?> openOrders(@RequestParam(required = false) String format) {
        return respond("procurement-open-orders", "procurement-open-orders", service.openOrders(), format, com.bebone.reporting.ReportExportService.nullSafeMap());
    }

    @GetMapping("/overdue-deliveries")
    @Operation(summary = "Overdue deliveries; format=csv|xlsx (permission: procurement:read)")
    public ResponseEntity<?> overdueDeliveries(@RequestParam(required = false) String format) {
        return respond("procurement-overdue-deliveries", "procurement-overdue-deliveries",
                service.overdueDeliveries(), format, com.bebone.reporting.ReportExportService.nullSafeMap());
    }

    @GetMapping("/supplier-history")
    @Operation(summary = "Supplier purchase/receipt history; format=csv|xlsx (permission: procurement:read)")
    public ResponseEntity<?> supplierHistory(@RequestParam(required = false) Long supplierId,
                                             @RequestParam(required = false) String format) {
        return respond("procurement-supplier-history", "procurement-supplier-history",
                service.supplierHistory(supplierId), format, com.bebone.reporting.ReportExportService.nullSafeMap("supplierId", supplierId));
    }

    @GetMapping("/receipts")
    @Operation(summary = "Goods receipt summary; format=csv|xlsx (permission: procurement:read)")
    public ResponseEntity<?> receipts(@RequestParam(required = false) Long purchaseOrderId,
                                      @RequestParam(required = false) Long warehouseId,
                                      @RequestParam(required = false) String format) {
        return respond("procurement-receipts", "procurement-receipts",
                service.receiptSummary(purchaseOrderId, warehouseId), format,
                com.bebone.reporting.ReportExportService.nullSafeMap("purchaseOrderId", purchaseOrderId, "warehouseId", warehouseId));
    }

    @GetMapping("/outstanding-quantities")
    @Operation(summary = "Outstanding PO quantities; format=csv|xlsx (permission: procurement:read)")
    public ResponseEntity<?> outstanding(@RequestParam(required = false) Long purchaseOrderId,
                                         @RequestParam(required = false) String format) {
        return respond("procurement-outstanding-quantities", "procurement-outstanding-quantities",
                service.outstandingQuantities(purchaseOrderId), format, com.bebone.reporting.ReportExportService.nullSafeMap("purchaseOrderId", purchaseOrderId));
    }

    private ResponseEntity<?> respond(String reportName, String filename, List<?> rows,
                                      String format, Map<String, Object> auditSummary) {
        if (!exporter.isExport(format)) {
            return ResponseEntity.ok()
                    .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                    .body(rows);
        }
        return exporter.export(format, reportName, exporter.tableFromItems(filename, rows), auditSummary);
    }
}
