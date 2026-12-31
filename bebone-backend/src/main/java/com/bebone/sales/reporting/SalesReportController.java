package com.bebone.sales.reporting;

import com.bebone.reporting.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/sales")
@Tag(name = "Sales Reports", description = "Permission-scoped sales order and customer summaries; totals are non-statutory operational figures")
public class SalesReportController {
    private final SalesReportService service;
    private final ReportExportService exporter;

    public SalesReportController(SalesReportService service, ReportExportService exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping("/orders")
    @Operation(summary = "Sales order register/report; filters by date, status, customer and warehouse; format=csv|xlsx (sales:read)")
    public ResponseEntity<?> orders(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) LocalDate from,
                                    @RequestParam(required = false) LocalDate to,
                                    @RequestParam(required = false) Long customerId,
                                    @RequestParam(required = false) Long productId,
                                    @RequestParam(required = false) Long warehouseId,
                                    @RequestParam(required = false) String format) {
        List<SalesReportDtos.OrderSummary> rows = service.orderRegister(
                new SalesReportService.Filters(from, to, status, customerId, productId, warehouseId));
        return respond("sales-orders", "sales-orders", rows, format,
                com.bebone.reporting.ReportExportService.nullSafeMap("from", from, "to", to, "status", status, "customerId", customerId, "warehouseId", warehouseId));
    }

    @GetMapping("/by-customer")
    @Operation(summary = "Sales summary by customer; filters by date, status and warehouse; format=csv|xlsx (sales:read)")
    public ResponseEntity<?> byCustomer(@RequestParam(required = false) Long customerId,
                                        @RequestParam(required = false) LocalDate from,
                                        @RequestParam(required = false) LocalDate to,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(required = false) Long warehouseId,
                                        @RequestParam(required = false) String format) {
        List<SalesReportDtos.CustomerSummary> rows = service.byCustomer(
                new SalesReportService.Filters(from, to, status, customerId, null, warehouseId));
        return respond("sales-by-customer", "sales-by-customer", rows, format,
                com.bebone.reporting.ReportExportService.nullSafeMap("from", from, "to", to, "customerId", customerId, "warehouseId", warehouseId));
    }

    @GetMapping("/by-product")
    @Operation(summary = "Sales summary by product; filters by date, status, customer and warehouse; format=csv|xlsx (sales:read)")
    public ResponseEntity<?> byProduct(@RequestParam(required = false) Long productId,
                                       @RequestParam(required = false) LocalDate from,
                                       @RequestParam(required = false) LocalDate to,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) Long customerId,
                                       @RequestParam(required = false) Long warehouseId,
                                       @RequestParam(required = false) String format) {
        List<SalesReportDtos.ProductSummary> rows = service.byProduct(
                new SalesReportService.Filters(from, to, status, customerId, productId, warehouseId));
        return respond("sales-by-product", "sales-by-product", rows, format,
                com.bebone.reporting.ReportExportService.nullSafeMap("from", from, "to", to, "productId", productId, "warehouseId", warehouseId));
    }

    private ResponseEntity<?> respond(String reportName, String filename, List<?> rows,
                                      String format, java.util.Map<String, Object> auditSummary) {
        if (!exporter.isExport(format)) {
            return ResponseEntity.ok()
                    .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                    .body(rows);
        }
        return exporter.export(format, reportName, exporter.tableFromItems(filename, rows), auditSummary);
    }
}
