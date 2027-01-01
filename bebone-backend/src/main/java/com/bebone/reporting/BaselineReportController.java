package com.bebone.reporting;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Baseline Reports", description = "Location-scoped inventory and sales summaries; operational totals are non-statutory")
public class BaselineReportController {
    private final BaselineReportService service;
    private final ReportExportService exporter;
    private final com.bebone.reporting.finance.FinanceReportingService financeReports;

    public BaselineReportController(BaselineReportService service, ReportExportService exporter,
                                    com.bebone.reporting.finance.FinanceReportingService financeReports) {
        this.service = service;
        this.exporter = exporter;
        this.financeReports = financeReports;
    }

    @GetMapping("/inventory-summary")
    @Operation(summary = "Inventory report; filters by warehouse, product, q; format=csv|xlsx (inventory:read)")
    public ResponseEntity<?> inventorySummary(@RequestParam(required = false) Long warehouseId,
                                              @RequestParam(required = false) Long productId,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(required = false) String format) {
        BaselineReportDtos.Envelope report = service.inventorySummary(warehouseId, productId, q);
        return respond("inventory-summary", "inventory-summary", report, format);
    }

    @GetMapping("/sales-summary")
    @Operation(summary = "Sales summary with finance source boundary label; filters by date, customer, product, warehouse, status, groupBy; format=csv|xlsx (sales:read)")
    public ResponseEntity<?> salesSummary(@RequestParam(required = false) LocalDate from,
                                          @RequestParam(required = false) LocalDate to,
                                          @RequestParam(required = false) Long customerId,
                                          @RequestParam(required = false) Long productId,
                                          @RequestParam(required = false) Long warehouseId,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String groupBy,
                                          @RequestParam(required = false) String format) {
        BaselineReportDtos.Envelope report = service.salesSummary(from, to, customerId, productId, warehouseId, status, groupBy);
        return respond("sales-summary", "sales-summary", report, format);
    }

    @GetMapping("/sales/products")
    @Operation(summary = "Sales by product with returns/net measure; format=csv|xlsx (sales:read)")
    public ResponseEntity<?> salesProducts(@RequestParam(required = false) LocalDate from,
                                           @RequestParam(required = false) LocalDate to,
                                           @RequestParam(required = false) Long productId,
                                           @RequestParam(required = false) Long warehouseId,
                                           @RequestParam(required = false) String status,
                                           @RequestParam(required = false) String format) {
        var report = financeReports.salesByProduct(from, to, productId, warehouseId, status);
        return respondEnvelope("sales-by-product", report, format);
    }

    @GetMapping("/procurement")
    @Operation(summary = "Procurement commitments/receipts summary; format=csv|xlsx (procurement:read)")
    public ResponseEntity<?> procurement(@RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to,
                                         @RequestParam(required = false) Long supplierId,
                                         @RequestParam(required = false) Long warehouseId,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String format) {
        var report = financeReports.procurementSummary(from, to, supplierId, warehouseId, status);
        return respondEnvelope("procurement-summary", report, format);
    }

    @GetMapping("/inventory")
    @Operation(summary = "Inventory position by product/warehouse from posted ledger; format=csv|xlsx (inventory:read)")
    public ResponseEntity<?> inventory(@RequestParam(required = false) Long warehouseId,
                                       @RequestParam(required = false) Long productId,
                                       @RequestParam(required = false) LocalDate asOf,
                                       @RequestParam(required = false) String format) {
        var report = financeReports.inventoryPosition(warehouseId, productId, asOf);
        return respondEnvelope("inventory-position", report, format);
    }

    @GetMapping("/inventory/valuation")
    @Operation(summary = "Inventory valuation (weighted-average receipt cost, disclosed assumptions); format=csv|xlsx (inventory:read)")
    public ResponseEntity<?> valuation(@RequestParam(required = false) Long warehouseId,
                                       @RequestParam(required = false) Long productId,
                                       @RequestParam(required = false) LocalDate asOf,
                                       @RequestParam(required = false) String format) {
        var report = financeReports.inventoryValuation(warehouseId, productId, asOf);
        return respondEnvelope("inventory-valuation", report, format);
    }

    @GetMapping("/returns")
    @Operation(summary = "Returns/rejections summary; format=csv|xlsx (distribution:read/procurement:read)")
    public ResponseEntity<?> returns(@RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to,
                                     @RequestParam(required = false) Long warehouseId,
                                     @RequestParam(required = false) String format) {
        var report = financeReports.returnsSummary(from, to, warehouseId);
        return respondEnvelope("returns-summary", report, format);
    }

    @GetMapping("/distribution")
    @Operation(summary = "Distribution/fulfilment summary; format=csv|xlsx (distribution:read)")
    public ResponseEntity<?> distribution(@RequestParam(required = false) LocalDate from,
                                          @RequestParam(required = false) LocalDate to,
                                          @RequestParam(required = false) Long warehouseId,
                                          @RequestParam(required = false) String format) {
        var report = financeReports.distributionSummary(from, to, warehouseId);
        return respondEnvelope("distribution-summary", report, format);
    }

    private ResponseEntity<?> respond(String reportName, String filename,
                                      BaselineReportDtos.Envelope report, String format) {
        if (!exporter.isExport(format)) {
            return ResponseEntity.ok()
                    .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                    .body(report);
        }
        ReportExportService.ReportTable table = exporter.tableFromItems(filename, report.rows());
        Map<String, Object> details = new java.util.LinkedHashMap<>(report.filters());
        details.put("nonStatutory", report.nonStatutory());
        details.put("financeBoundaryLabel", report.financeBoundaryLabel());
        return exporter.export(format, reportName, table, details);
    }

    private <T> ResponseEntity<?> respondEnvelope(String name, com.bebone.reporting.finance.FinanceReportDtos.Envelope<T> report, String format) {
        if (!exporter.isExport(format)) {
            return ResponseEntity.ok()
                    .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                    .body(report);
        }
        ReportExportService.ReportTable table = exporter.tableFromItems(name, report.rows());
        Map<String, Object> details = new java.util.LinkedHashMap<>(report.meta().filters());
        details.put("nonStatutory", report.meta().nonStatutory());
        details.put("financeBoundaryLabel", report.meta().financeBoundaryLabel());
        details.put("kpiDefinition", report.meta().kpiDefinition());
        return exporter.export(format, name, table, details);
    }
}
