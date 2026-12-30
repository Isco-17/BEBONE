package com.bebone.inventory;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Inventory", description = "Auditable stock ledger, lots, stock operations, approvals, balances and stock counts")
public class InventoryController {
    private final StockOperationService operations;
    private final InventoryQueryService queries;
    private final InventoryThresholdService thresholds;
    private final LotService lots;
    private final InventoryApprovalService approvals;

    public InventoryController(StockOperationService operations, InventoryQueryService queries,
                               InventoryThresholdService thresholds, LotService lots,
                               InventoryApprovalService approvals) {
        this.operations = operations;
        this.queries = queries;
        this.thresholds = thresholds;
        this.lots = lots;
        this.approvals = approvals;
    }

    @GetMapping("/inventory/balances")
    @Operation(summary = "Query permission-scoped stock-on-hand balances (inventory:read)")
    public PageResponse<InventoryDtos.BalanceResponse> balances(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long lotId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = {"warehouseId", "productId"}) Pageable pageable) {
        return queries.listBalances(productId, warehouseId, q, lotId, pageable);
    }

    @GetMapping("/inventory/movements")
    @Operation(summary = "Search permission-scoped posted movement history (inventory:read)")
    public PageResponse<InventoryDtos.MovementResponse> movements(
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
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return queries.listMovements(productId, warehouseId, movementType, status, reference,
                sourceReference, lotId, storageLocationId, from, to, pageable);
    }

    @GetMapping("/inventory/movements/{id}")
    @Operation(summary = "Get a single stock movement (inventory:read)")
    public InventoryDtos.MovementResponse movement(@PathVariable Long id) {
        return queries.getMovement(id);
    }

    @GetMapping("/inventory/lots")
    @Operation(summary = "List permission-scoped batch/lot records (inventory:read)")
    public PageResponse<InventoryDtos.LotResponse> lots(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) InventoryLot.Status status,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        return lots.listLots(productId, warehouseId, status, q, pageable);
    }

    @PostMapping("/inventory/lots")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a batch/lot with optional expiry date (inventory:post)")
    public InventoryDtos.LotResponse createLot(@Valid @RequestBody InventoryDtos.CreateLotRequest request) {
        return lots.createLot(request);
    }

    @PostMapping("/inventory/lots/{id}/quarantine")
    @Operation(summary = "Quarantine a batch/lot (inventory:adjust)")
    public InventoryDtos.LotResponse quarantineLot(@PathVariable Long id) {
        return lots.quarantine(id);
    }

    @PostMapping("/inventory/lots/{id}/activate")
    @Operation(summary = "Release a quarantined batch/lot (inventory:adjust)")
    public InventoryDtos.LotResponse activateLot(@PathVariable Long id) {
        return lots.activate(id);
    }

    @GetMapping("/inventory/approval-events")
    @Operation(summary = "List inventory approval decisions (inventory:read)")
    public PageResponse<InventoryDtos.ApprovalEventResponse> approvalEvents(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) Long entityId,
            Pageable pageable) {
        return approvals.list(entityType, entityId, pageable);
    }

    @PostMapping("/inventory/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post a stock receipt against an authorised source reference (inventory:post)")
    public InventoryDtos.MovementResponse receipt(@Valid @RequestBody InventoryDtos.StockMovementRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postReceipt(request, idempotencyKey);
    }

    @PostMapping("/inventory/opening-balances")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post a controlled opening balance movement (inventory:adjust)")
    public InventoryDtos.MovementResponse openingBalance(
            @Valid @RequestBody InventoryDtos.OpeningBalanceRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postOpeningBalance(request, idempotencyKey);
    }

    @PostMapping("/inventory/issues")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post a stock issue with FEFO lot selection (inventory:post)")
    public InventoryDtos.MovementResponse issue(@Valid @RequestBody InventoryDtos.StockMovementRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postIssue(request, idempotencyKey);
    }

    @PostMapping("/inventory/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post an atomic warehouse transfer (inventory:post)")
    public InventoryDtos.TransferResponse transfer(@Valid @RequestBody InventoryDtos.TransferRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postTransfer(request, idempotencyKey);
    }

    @PostMapping("/inventory/transfers/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a transfer request for approval (inventory:post)")
    public InventoryDtos.TransferResponse createTransferRequest(
            @Valid @RequestBody InventoryDtos.TransferRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.createTransferRequest(request, idempotencyKey);
    }

    @PostMapping("/inventory/transfers/{id}/submit")
    @Operation(summary = "Submit a draft transfer request for approval (inventory:post)")
    public InventoryDtos.TransferResponse submitTransfer(@PathVariable Long id) {
        return operations.submitTransfer(id);
    }

    @PostMapping("/inventory/transfers/{id}/approve")
    @Operation(summary = "Approve and post a submitted transfer (inventory:adjust)")
    public InventoryDtos.TransferResponse approveTransfer(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        return operations.approveTransfer(id, request);
    }

    @PostMapping("/inventory/transfers/{id}/reject")
    @Operation(summary = "Reject a submitted transfer (inventory:adjust)")
    public InventoryDtos.TransferResponse rejectTransfer(@PathVariable Long id,
            @Valid @RequestBody InventoryDtos.ApprovalDecisionRequest request) {
        return operations.rejectTransfer(id, request);
    }

    @PostMapping("/inventory/transfers/{id}/cancel")
    @Operation(summary = "Cancel a draft or submitted transfer (inventory:post)")
    public InventoryDtos.TransferResponse cancelTransfer(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        return operations.cancelTransfer(id, request);
    }

    @GetMapping("/inventory/transfers")
    @Operation(summary = "List permission-scoped transfers (inventory:read)")
    public PageResponse<InventoryDtos.TransferResponse> transfers(
            @RequestParam(required = false) Long sourceWarehouseId,
            @RequestParam(required = false) Long destinationWarehouseId,
            @PageableDefault(size = 20) Pageable pageable) {
        return queries.listTransfers(sourceWarehouseId, destinationWarehouseId, pageable);
    }

    @GetMapping("/inventory/transfers/{id}")
    @Operation(summary = "Get a transfer (inventory:read)")
    public InventoryDtos.TransferResponse transfer(@PathVariable Long id) {
        return queries.getTransfer(id);
    }

    @PostMapping("/inventory/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Post an authorised signed adjustment (inventory:adjust)")
    public InventoryDtos.MovementResponse adjustment(@Valid @RequestBody InventoryDtos.AdjustmentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postAdjustment(request, idempotencyKey);
    }

    @PostMapping("/inventory/returns")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a return with condition/disposition (inventory:post)")
    public InventoryDtos.MovementResponse returnStock(@Valid @RequestBody InventoryDtos.ReturnRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postReturn(request, idempotencyKey);
    }

    @PostMapping("/inventory/movements/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reverse a posted movement or atomic transfer (inventory:adjust)")
    public InventoryDtos.MovementResponse reverse(@PathVariable Long id,
            @Valid @RequestBody InventoryDtos.ReversalRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.reverseMovement(id, request, idempotencyKey);
    }

    @PostMapping("/inventory/counts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a draft stock count (inventory:post)")
    public InventoryDtos.CountResponse createCount(@Valid @RequestBody InventoryDtos.CreateCountRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.createCount(request, idempotencyKey);
    }

    @GetMapping("/inventory/counts")
    @Operation(summary = "List permission-scoped stock counts (inventory:read)")
    public PageResponse<InventoryDtos.CountResponse> counts(
            @RequestParam(required = false) Long warehouseId,
            @PageableDefault(size = 20) Pageable pageable) {
        return queries.listCounts(warehouseId, pageable);
    }

    @GetMapping("/inventory/counts/{id}")
    @Operation(summary = "Get a stock count (inventory:read)")
    public InventoryDtos.CountResponse count(@PathVariable Long id) {
        return queries.getCount(id);
    }

    @PostMapping("/inventory/counts/{id}/submit")
    @Operation(summary = "Submit a draft count for approval (inventory:post)")
    public InventoryDtos.CountResponse submitCount(@PathVariable Long id) {
        return operations.submitCount(id);
    }

    @PostMapping("/inventory/counts/{id}/post")
    @Operation(summary = "Post approved count variances to the ledger (inventory:adjust)")
    public InventoryDtos.CountResponse postCount(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest decision,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postCount(id, decision, idempotencyKey);
    }

    @PostMapping("/inventory/counts/{id}/reject")
    @Operation(summary = "Reject a submitted stock count (inventory:adjust)")
    public InventoryDtos.CountResponse rejectCount(@PathVariable Long id,
            @Valid @RequestBody InventoryDtos.ApprovalDecisionRequest request) {
        return operations.rejectCount(id, request);
    }

    @PostMapping("/inventory/counts/{id}/cancel")
    @Operation(summary = "Cancel a draft or submitted stock count (inventory:post)")
    public InventoryDtos.CountResponse cancelCount(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        return operations.cancelCount(id, request);
    }

    @GetMapping("/inventory/reconciliation")
    @Operation(summary = "Reconcile balance projection against posted ledger (inventory:read)")
    public InventoryDtos.ReconciliationResponse reconciliation() {
        return queries.reconcile();
    }

    @PutMapping("/warehouses/{warehouseId}/products/{productId}/low-stock-threshold")
    @Operation(summary = "Set warehouse-specific low-stock threshold (inventory:manage)")
    public InventoryDtos.BalanceResponse setThreshold(@PathVariable Long warehouseId,
            @PathVariable Long productId, @Valid @RequestBody InventoryDtos.ThresholdRequest request) {
        return thresholds.setThreshold(warehouseId, productId, request);
    }

    @GetMapping("/warehouses/{warehouseId}/products/{productId}/low-stock-threshold")
    @Operation(summary = "Get effective low-stock threshold for a product in a warehouse (inventory:read)")
    public InventoryDtos.BalanceResponse getThreshold(@PathVariable Long warehouseId,
            @PathVariable Long productId) {
        return thresholds.getThreshold(warehouseId, productId);
    }

    @DeleteMapping("/warehouses/{warehouseId}/products/{productId}/low-stock-threshold")
    @Operation(summary = "Remove warehouse-specific low-stock threshold override (inventory:manage)")
    public void deleteThreshold(@PathVariable Long warehouseId, @PathVariable Long productId) {
        thresholds.deleteThreshold(warehouseId, productId);
    }
}
