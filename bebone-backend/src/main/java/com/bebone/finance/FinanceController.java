package com.bebone.finance;

import com.bebone.reporting.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Finance Boundary", description = "Non-statutory invoice and payment references; reconciliation requires explicit configuration approval")
public class FinanceController {
    private final FinanceService service;
    private final ReportExportService exporter;

    public FinanceController(FinanceService service, ReportExportService exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping("/finance/boundary")
    @Operation(summary = "Finance boundary statement and reconciliation status (finance:read)")
    public FinanceDtos.FinanceBoundaryResponse boundary() {
        return service.boundary();
    }

    @GetMapping("/finance/readiness")
    @Operation(summary = "M8 finance/reporting readiness and known limitations (finance:read)")
    public java.util.Map<String, Object> readiness() {
        return service.readiness();
    }

    @PostMapping("/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record an invoice reference for an approved/fulfilled sales order (finance:manage)")
    public FinanceDtos.InvoiceResponse createInvoice(@Valid @RequestBody FinanceDtos.CreateInvoiceRequest request) {
        return service.createInvoice(request);
    }

    @GetMapping("/invoices")
    @Operation(summary = "List permission-scoped invoice references; format=csv|xlsx (finance:read)")
    public ResponseEntity<?> listInvoices(@RequestParam(required = false) Long salesOrderId,
                                          @RequestParam(required = false) Invoice.Status status,
                                          @RequestParam(required = false) LocalDate from,
                                          @RequestParam(required = false) LocalDate to,
                                          @RequestParam(required = false) String format) {
        List<FinanceDtos.InvoiceResponse> rows = service.listInvoices(salesOrderId, status, from, to);
        return respond("finance-invoices", "finance-invoices", rows, format,
                ReportExportService.nullSafeMap("salesOrderId", salesOrderId, "status", status, "from", from, "to", to));
    }

    @GetMapping("/invoices/{id}")
    @Operation(summary = "Get an invoice reference by id (finance:read)")
    public FinanceDtos.InvoiceResponse getInvoice(@PathVariable Long id) {
        return service.getInvoice(id);
    }

    @PostMapping("/payment-references")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a payment reference; linked to an invoice or global-scope unlinked (finance:manage)")
    public FinanceDtos.PaymentResponse createPayment(@Valid @RequestBody FinanceDtos.CreatePaymentRequest request) {
        return service.createPayment(request);
    }

    @GetMapping("/payment-references")
    @Operation(summary = "List permission-scoped payment references; format=csv|xlsx (finance:read)")
    public ResponseEntity<?> listPayments(@RequestParam(required = false) Long invoiceId,
                                          @RequestParam(required = false) PaymentReference.ReconciliationStatus status,
                                          @RequestParam(required = false) LocalDate from,
                                          @RequestParam(required = false) LocalDate to,
                                          @RequestParam(required = false) String format) {
        List<FinanceDtos.PaymentResponse> rows = service.listPayments(invoiceId, status, from, to);
        return respond("finance-payment-references", "finance-payment-references", rows, format,
                ReportExportService.nullSafeMap("invoiceId", invoiceId, "status", status, "from", from, "to", to));
    }

    @GetMapping("/payment-references/{id}")
    @Operation(summary = "Get a payment reference by id (finance:read)")
    public FinanceDtos.PaymentResponse getPayment(@PathVariable Long id) {
        return service.getPayment(id);
    }

    @PostMapping("/payment-references/{id}/reconcile")
    @Operation(summary = "Reconcile a payment reference when the finance boundary allows it (finance:manage)")
    public FinanceDtos.PaymentResponse reconcile(@PathVariable Long id,
                                                 @RequestBody(required = false) FinanceDtos.ReconcilePaymentRequest request) {
        return service.reconcilePayment(id, request);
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
