package com.bebone.inventory;

import com.bebone.common.PageResponse;
import com.bebone.reporting.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/inventory")
@Tag(name = "Inventory Reports", description = "Permission-scoped stock-on-hand, movement history and low-stock reports")
public class InventoryReportController {
    private final InventoryQueryService queries;
    private final ReportExportService exporter;

    public InventoryReportController(InventoryQueryService queries, ReportExportService exporter) {
        this.queries = queries;
        this.exporter = exporter;
    }

    @GetMapping("/stock-on-hand")
    @Operation(summary = "Stock-on-hand report; supply format=csv|xlsx for export (inventory:read)")
    public ResponseEntity<?> stockOnHand(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long lotId,
            @RequestParam(required = false) String format) {
        InventoryDtos.StockOnHandReportResponse report = queries.stockOnHandReport(productId, warehouseId, q, lotId);
        if (!exporter.isExport(format)) return ResponseEntity.ok(report);
        List<List<String>> rows = report.lines().stream()
                .map(b -> Arrays.asList(str(b.warehouseCode()), str(b.productSku()), str(b.productName()),
                        str(b.baseUomCode()), b.quantityOnHand().toPlainString(),
                        b.lowStockThreshold() == null ? "" : b.lowStockThreshold().toPlainString(),
                        str(b.lotNumber()), str(b.expiryDate())))
                .toList();
        return exporter.export(format, "stock-on-hand",
                new ReportExportService.ReportTable("stock-on-hand",
                        List.of("warehouseCode", "productSku", "productName", "baseUom",
                                "quantityOnHand", "lowStockThreshold", "lotNumber", "expiryDate"), rows),
                ReportExportService.nullSafeMap("productId", productId, "warehouseId", warehouseId));
    }

    @GetMapping("/movement-history")
    @Operation(summary = "Movement history report; supply format=csv|xlsx for export (inventory:read)")
    public ResponseEntity<?> movementHistory(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) StockMovement.Type movementType,
            @RequestParam(required = false) StockMovement.Status status,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) String sourceReference,
            @RequestParam(required = false) Long lotId,
            @RequestParam(required = false) Long storageLocationId,
            @RequestParam(required = false) OffsetDateTime from,
            @RequestParam(required = false) OffsetDateTime to,
            @RequestParam(required = false) String format,
            @PageableDefault(size = 100, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        PageResponse<InventoryDtos.MovementResponse> report = queries.listMovements(productId, warehouseId,
                movementType, status, reference, sourceReference, lotId, storageLocationId, from, to, pageable);
        if (!exporter.isExport(format)) return ResponseEntity.ok(report);
        List<List<String>> rows = report.items().stream()
                .map(m -> Arrays.asList(str(m.reference()), str(m.movementType()),
                        str(m.warehouseCode()), str(m.productSku()), m.quantityDelta().toPlainString(),
                        str(m.baseUomCode()), str(m.sourceReference()), str(m.reason()),
                        str(m.createdByUsername()), m.createdAt().toString(),
                        str(m.lotNumber()), str(m.expiryDate()),
                        str(m.sourceUomId()), str(m.sourceQuantity())))
                .toList();
        return exporter.export(format, "movement-history",
                new ReportExportService.ReportTable("movement-history",
                        List.of("reference", "movementType", "warehouseCode", "productSku", "quantityDelta",
                                "baseUom", "sourceReference", "reason", "createdBy", "createdAt",
                                "lotNumber", "expiryDate", "sourceUomId", "sourceQuantity"), rows),
                ReportExportService.nullSafeMap("productId", productId, "warehouseId", warehouseId, "from", from, "to", to));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "List items at or below configured threshold; format=csv|xlsx for export (inventory:read)")
    public ResponseEntity<?> lowStock(
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) String format) {
        List<InventoryDtos.BalanceResponse> report = queries.lowStockReport(warehouseId, productId);
        if (!exporter.isExport(format)) return ResponseEntity.ok(report);
        List<List<String>> rows = report.stream()
                .map(b -> Arrays.asList(str(b.warehouseCode()), str(b.productSku()), str(b.productName()),
                        str(b.baseUomCode()), b.quantityOnHand().toPlainString(),
                        b.lowStockThreshold() == null ? "" : b.lowStockThreshold().toPlainString()))
                .toList();
        return exporter.export(format, "low-stock",
                new ReportExportService.ReportTable("low-stock",
                        List.of("warehouseCode", "productSku", "productName", "baseUom",
                                "quantityOnHand", "lowStockThreshold"), rows),
                ReportExportService.nullSafeMap("warehouseId", warehouseId, "productId", productId));
    }

    private String str(Object value) { return value == null ? "" : value.toString(); }
}
