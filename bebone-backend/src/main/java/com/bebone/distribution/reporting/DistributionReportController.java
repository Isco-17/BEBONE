package com.bebone.distribution.reporting;

import com.bebone.distribution.consignment.Consignment;
import com.bebone.distribution.consignment.ConsignmentRepository;
import com.bebone.distribution.delivery.DeliveryAttempt;
import com.bebone.distribution.delivery.DeliveryAttemptRepository;
import com.bebone.distribution.returns.ReturnCase;
import com.bebone.distribution.returns.ReturnCaseRepository;
import com.bebone.reporting.ReportExportService;
import org.springframework.http.ResponseEntity;
import com.bebone.security.PermissionGuard;
import com.bebone.common.ForbiddenException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@Transactional
@RequestMapping("/api/v1/reports/distribution")
@Tag(name = "Distribution Reports", description = "Dispatch, delivery and return operational reports")
public class DistributionReportController {
    private final ConsignmentRepository consignments;
    private final DeliveryAttemptRepository attempts;
    private final ReturnCaseRepository returns;
    private final PermissionGuard permissions;
    private final ReportExportService exporter;

    public DistributionReportController(ConsignmentRepository consignments, DeliveryAttemptRepository attempts,
                                        ReturnCaseRepository returns, PermissionGuard permissions,
                                        ReportExportService exporter) {
        this.consignments = consignments; this.attempts = attempts; this.returns = returns;
        this.permissions = permissions; this.exporter = exporter;
    }

    public record DispatchReportRow(Long consignmentId, String consignmentNumber, Long salesOrderId, Long warehouseId,
                                    Consignment.Status status, String carrierName, String vehicleReference,
                                    OffsetDateTime dispatchedAt, BigDecimal totalQuantity, BigDecimal deliveredQuantity) {}

    public record ExceptionReportRow(String type, Long id, String reference, Long warehouseId, String status,
                                     String detail, OffsetDateTime occurredAt) {}

    public record ReturnReportRow(Long returnCaseId, String returnNumber, Long salesOrderId, Long warehouseId,
                                  ReturnCase.Status status, BigDecimal requestedQuantity, BigDecimal approvedRestockQuantity,
                                  BigDecimal postedRestockQuantity, OffsetDateTime createdAt) {}

    @GetMapping("/dispatches")
    @PreAuthorize("@permissions.has('distribution:read')")
    @Operation(summary = "Dispatch report; format=csv|xlsx (distribution:read)")
    public ResponseEntity<?> dispatches(@RequestParam(required = false) Long warehouseId,
                                        @RequestParam(required = false) Consignment.Status status,
                                        @RequestParam(required = false) OffsetDateTime from,
                                        @RequestParam(required = false) OffsetDateTime to,
                                        @RequestParam(required = false) String format) {
        List<Long> accessible = accessible(warehouseId);
        List<DispatchReportRow> rows = consignments.findAll().stream()
                .filter(c -> accessible.contains(c.getWarehouseId()))
                .filter(c -> status == null || c.getStatus() == status)
                .filter(c -> from == null || !reportTimestamp(c).isBefore(from))
                .filter(c -> to == null || !reportTimestamp(c).isAfter(to))
                .sorted(Comparator.comparing(Consignment::getCreatedAt).reversed())
                .map(c -> new DispatchReportRow(c.getId(), c.getConsignmentNumber(), c.getSalesOrderId(), c.getWarehouseId(),
                        c.getStatus(), c.getCarrierName(), c.getVehicleReference(), c.getDispatchedAt(),
                        c.getLines().stream().map(l -> l.getQuantity()).reduce(BigDecimal.ZERO, BigDecimal::add),
                        c.getLines().stream().map(l -> l.getDeliveredQuantity()).reduce(BigDecimal.ZERO, BigDecimal::add)))
                .toList();
        return respond("distribution-dispatches", "distribution-dispatches", rows, format,
                ReportExportService.nullSafeMap("warehouseId", warehouseId, "status", status, "from", from, "to", to));
    }

    @GetMapping("/exceptions")
    @PreAuthorize("@permissions.has('distribution:read')")
    @Operation(summary = "Delivery/return exceptions report; format=csv|xlsx (distribution:read)")
    public ResponseEntity<?> exceptions(@RequestParam(required = false) Long warehouseId,
                                        @RequestParam(required = false) OffsetDateTime from,
                                        @RequestParam(required = false) OffsetDateTime to,
                                        @RequestParam(required = false) String format) {
        List<Long> accessible = accessible(warehouseId);
        List<ExceptionReportRow> rows = new ArrayList<>();
        for (Consignment c : consignments.findAll()) {
            if (!accessible.contains(c.getWarehouseId())) continue;
            if (c.getStatus() == Consignment.Status.FAILED || c.getStatus() == Consignment.Status.PARTIALLY_DELIVERED) {
                rows.add(new ExceptionReportRow("CONSIGNMENT", c.getId(), c.getConsignmentNumber(), c.getWarehouseId(),
                        c.getStatus().name(), "Consignment requires follow-up", c.getUpdatedAt()));
            }
            for (DeliveryAttempt a : attempts.findByConsignmentIdOrderByAttemptNumberAsc(c.getId())) {
                if (a.getStatus() == DeliveryAttempt.Status.FAILED || a.getStatus() == DeliveryAttempt.Status.REFUSED
                        || a.getStatus() == DeliveryAttempt.Status.PARTIAL || a.getStatus() == DeliveryAttempt.Status.RESCHEDULED) {
                    rows.add(new ExceptionReportRow("DELIVERY_ATTEMPT", a.getId(), c.getConsignmentNumber(), c.getWarehouseId(),
                            a.getStatus().name(), a.getFailureReason(), a.getAttemptedAt()));
                }
            }
        }
        for (ReturnCase r : returns.findAll()) {
            if (!accessible.contains(r.getWarehouseId())) continue;
            boolean hasIssue = r.getLines().stream().anyMatch(l ->
                    (l.getDisposition() != null && l.getDisposition() != com.bebone.distribution.returns.ReturnCaseLine.Disposition.RESTOCK)
                            || l.getApprovedRestockQuantity().compareTo(l.getInspectedQuantity()) < 0);
            if (hasIssue || r.getStatus() == ReturnCase.Status.REJECTED || r.getStatus() == ReturnCase.Status.PARTIALLY_ACCEPTED) {
                rows.add(new ExceptionReportRow("RETURN_CASE", r.getId(), r.getReturnNumber(), r.getWarehouseId(),
                        r.getStatus().name(), r.getReason(), r.getUpdatedAt()));
            }
        }
        rows.sort(Comparator.comparing(ExceptionReportRow::occurredAt, Comparator.nullsLast(Comparator.reverseOrder())));
        List<ExceptionReportRow> filtered = rows.stream()
                .filter(r -> from == null || (r.occurredAt() != null && !r.occurredAt().isBefore(from)))
                .filter(r -> to == null || (r.occurredAt() != null && !r.occurredAt().isAfter(to)))
                .toList();
        return respond("distribution-exceptions", "distribution-exceptions", filtered, format,
                ReportExportService.nullSafeMap("warehouseId", warehouseId, "from", from, "to", to));
    }

    @GetMapping("/returns")
    @PreAuthorize("@permissions.has('distribution:read')")
    @Operation(summary = "Returns report; format=csv|xlsx (distribution:read)")
    public ResponseEntity<?> returnReport(@RequestParam(required = false) Long warehouseId,
                                          @RequestParam(required = false) ReturnCase.Status status,
                                          @RequestParam(required = false) OffsetDateTime from,
                                          @RequestParam(required = false) OffsetDateTime to,
                                          @RequestParam(required = false) String format) {
        List<Long> accessible = accessible(warehouseId);
        List<ReturnReportRow> rows = returns.findAll().stream()
                .filter(r -> accessible.contains(r.getWarehouseId()))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> from == null || !r.getCreatedAt().isBefore(from))
                .filter(r -> to == null || !r.getCreatedAt().isAfter(to))
                .sorted(Comparator.comparing(ReturnCase::getCreatedAt).reversed())
                .map(r -> new ReturnReportRow(r.getId(), r.getReturnNumber(), r.getSalesOrderId(), r.getWarehouseId(), r.getStatus(),
                        r.getLines().stream().map(l -> l.getRequestedQuantity()).reduce(BigDecimal.ZERO, BigDecimal::add),
                        r.getLines().stream().map(l -> l.getApprovedRestockQuantity()).reduce(BigDecimal.ZERO, BigDecimal::add),
                        r.getLines().stream().map(l -> l.getPostedRestockQuantity()).reduce(BigDecimal.ZERO, BigDecimal::add),
                        r.getCreatedAt()))
                .toList();
        return respond("distribution-returns", "distribution-returns", rows, format,
                ReportExportService.nullSafeMap("warehouseId", warehouseId, "status", status, "from", from, "to", to));
    }

    private ResponseEntity<?> respond(String reportName, String filename, List<?> rows,
                                      String format, Map<String, Object> auditSummary) {
        if (!exporter.isExport(format)) return ResponseEntity.ok(rows);
        return exporter.export(format, reportName, exporter.tableFromItems(filename, rows), auditSummary);
    }

    private OffsetDateTime reportTimestamp(Consignment c) {
        return c.getDispatchedAt() != null ? c.getDispatchedAt() : c.getCreatedAt();
    }

    private List<Long> accessible(Long warehouseId) {
        List<Long> ids = permissions.accessibleWarehouseIds();
        if (warehouseId != null) {
            if (!ids.contains(warehouseId)) throw new ForbiddenException("Warehouse is outside your assigned scope");
            return List.of(warehouseId);
        }
        return ids;
    }
}
