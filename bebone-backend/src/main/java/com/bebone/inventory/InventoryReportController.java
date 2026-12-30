package com.bebone.inventory;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/inventory")
@Tag(name = "Inventory Reports", description = "Permission-scoped stock-on-hand, movement history and low-stock reports")
public class InventoryReportController {
    private final InventoryQueryService queries;

    public InventoryReportController(InventoryQueryService queries) { this.queries = queries; }

    @GetMapping("/stock-on-hand")
    @Operation(summary = "Stock-on-hand report; supply format=csv for CSV export (inventory:read)")
    public ResponseEntity<?> stockOnHand(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long lotId,
            @RequestParam(required = false) String format) {
        InventoryDtos.StockOnHandReportResponse report = queries.stockOnHandReport(productId, warehouseId, q, lotId);
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(report);
        List<String[]> rows = report.lines().stream()
                .map(b -> new String[]{str(b.warehouseCode()), str(b.productSku()), str(b.productName()),
                        str(b.baseUomCode()), b.quantityOnHand().toPlainString(),
                        b.lowStockThreshold() == null ? "" : b.lowStockThreshold().toPlainString(),
                        str(b.lotNumber()), str(b.expiryDate())})
                .toList();
        return csv("stock-on-hand.csv",
                new String[]{"warehouseCode", "productSku", "productName", "baseUom",
                        "quantityOnHand", "lowStockThreshold", "lotNumber", "expiryDate"}, rows);
    }

    @GetMapping("/movement-history")
    @Operation(summary = "Movement history report; supply format=csv for CSV export (inventory:read)")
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
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(report);
        List<String[]> rows = report.items().stream()
                .map(m -> new String[]{str(m.reference()), str(m.movementType()),
                        str(m.warehouseCode()), str(m.productSku()), m.quantityDelta().toPlainString(),
                        str(m.baseUomCode()), str(m.sourceReference()), str(m.reason()),
                        str(m.createdByUsername()), m.createdAt().toString(),
                        str(m.lotNumber()), str(m.expiryDate()),
                        str(m.sourceUomId()), str(m.sourceQuantity())})
                .toList();
        return csv("movement-history.csv",
                new String[]{"reference", "movementType", "warehouseCode", "productSku", "quantityDelta",
                        "baseUom", "sourceReference", "reason", "createdBy", "createdAt",
                        "lotNumber", "expiryDate", "sourceUomId", "sourceQuantity"}, rows);
    }

    @GetMapping("/low-stock")
    @Operation(summary = "List items at or below configured threshold; format=csv for CSV export (inventory:read)")
    public ResponseEntity<?> lowStock(
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) String format) {
        List<InventoryDtos.BalanceResponse> report = queries.lowStockReport(warehouseId, productId);
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(report);
        List<String[]> rows = report.stream()
                .map(b -> new String[]{str(b.warehouseCode()), str(b.productSku()), str(b.productName()),
                        str(b.baseUomCode()), b.quantityOnHand().toPlainString(),
                        b.lowStockThreshold() == null ? "" : b.lowStockThreshold().toPlainString()})
                .toList();
        return csv("low-stock.csv",
                new String[]{"warehouseCode", "productSku", "productName", "baseUom",
                        "quantityOnHand", "lowStockThreshold"}, rows);
    }

    private ResponseEntity<String> csv(String filename, String[] header, List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, header);
        rows.forEach(row -> appendRow(sb, row));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(sb.toString());
    }

    private void appendRow(StringBuilder sb, String[] fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append(',');
            String value = fields[i] == null ? "" : fields[i];
            sb.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        sb.append("\r\n");
    }

    private String str(Object value) { return value == null ? "" : value.toString(); }
}
