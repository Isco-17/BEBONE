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

    public BaselineReportController(BaselineReportService service, ReportExportService exporter) {
        this.service = service;
        this.exporter = exporter;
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
}
