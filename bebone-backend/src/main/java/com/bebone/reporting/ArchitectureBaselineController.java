package com.bebone.reporting;

import com.bebone.audit.AuditService;
import com.bebone.common.ForbiddenException;
import com.bebone.common.PageResponse;
import com.bebone.distribution.consignment.ConsignmentDtos;
import com.bebone.distribution.consignment.ConsignmentService;
import com.bebone.distribution.delivery.DeliveryDtos;
import com.bebone.distribution.delivery.DeliveryService;
import com.bebone.inventory.InventoryDtos;
import com.bebone.inventory.InventoryQueryService;
import com.bebone.inventory.StockMovement;
import com.bebone.inventory.StockOperationService;
import com.bebone.inventory.StockTransfer;
import com.bebone.security.PermissionGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Architecture Baseline API", description = "Versioned REST paths defined in the system architecture baseline, delegating to approved module services")
public class ArchitectureBaselineController {
    private final InventoryQueryService queries;
    private final StockOperationService operations;
    private final ConsignmentService consignments;
    private final DeliveryService deliveries;
    private final PermissionGuard permissions;
    private final AuditService audit;

    public ArchitectureBaselineController(InventoryQueryService queries, StockOperationService operations,
                                          ConsignmentService consignments, DeliveryService deliveries,
                                          PermissionGuard permissions, AuditService audit) {
        this.queries = queries;
        this.operations = operations;
        this.consignments = consignments;
        this.deliveries = deliveries;
        this.permissions = permissions;
        this.audit = audit;
    }

    @GetMapping("/warehouses/{id}/stock")
    @Operation(summary = "View permission-scoped stock for a warehouse (inventory:read)")
    public PageResponse<InventoryDtos.BalanceResponse> warehouseStock(@PathVariable Long id,
            @RequestParam(required = false) Long productId,
            @PageableDefault(size = 20, sort = {"warehouseId", "productId"}) Pageable pageable) {
        return queries.listBalances(productId, id, null, null, pageable);
    }

    @GetMapping("/stock-movements")
    @Operation(summary = "Search permission-scoped stock ledger movements (inventory:read)")
    public PageResponse<InventoryDtos.MovementResponse> stockMovements(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) StockMovement.Type movementType,
            @RequestParam(required = false) StockMovement.Status status,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) String sourceReference,
            @RequestParam(required = false) OffsetDateTime from,
            @RequestParam(required = false) OffsetDateTime to,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return queries.listMovements(productId, warehouseId, movementType, status, reference,
                sourceReference, null, null, from, to, pageable);
    }

    @PostMapping("/stock-receipts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a stock receipt against an authorised source reference (inventory:post)")
    public InventoryDtos.MovementResponse stockReceipt(
            @Valid @RequestBody InventoryDtos.StockMovementRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.postReceipt(request, idempotencyKey);
    }

    @PostMapping("/stock-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a transfer request (inventory:post)")
    public InventoryDtos.TransferResponse createTransfer(
            @Valid @RequestBody InventoryDtos.TransferRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return operations.createTransferRequest(request, idempotencyKey);
    }

    @PostMapping("/stock-transfers/{id}/submit")
    @Operation(summary = "Submit a transfer request for approval (inventory:post)")
    public InventoryDtos.TransferResponse submitTransfer(@PathVariable Long id) {
        return operations.submitTransfer(id);
    }

    @PostMapping("/stock-transfers/{id}/approve")
    @Operation(summary = "Approve a submitted transfer (separation of duties, inventory:adjust)")
    public InventoryDtos.TransferResponse approveTransfer(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        return operations.approveTransfer(id, request);
    }

    @PostMapping("/stock-transfers/{id}/dispatch")
    @Operation(summary = "Dispatch an approved transfer; posts both legs atomically (inventory:adjust)")
    public InventoryDtos.TransferResponse dispatchTransfer(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        return operations.approveTransfer(id, request);
    }

    @PostMapping("/stock-transfers/{id}/receive")
    @PreAuthorize("@permissions.has('inventory:post')")
    @Operation(summary = "Confirm receipt of a posted transfer at the destination warehouse (inventory:post)")
    public InventoryDtos.TransferResponse receiveTransfer(@PathVariable Long id,
            @RequestBody(required = false) InventoryDtos.ApprovalDecisionRequest request) {
        InventoryDtos.TransferResponse transfer = queries.getTransfer(id);
        if (transfer.status() != StockTransfer.Status.POSTED) {
            throw new IllegalArgumentException("Only posted transfers can be received");
        }
        if (!permissions.canOperateWarehouse(transfer.destinationWarehouseId())) {
            throw new ForbiddenException("You do not have operating access to the destination warehouse");
        }
        audit.record("STOCK_TRANSFER_RECEIVED", "STOCK_TRANSFER", transfer.reference(),
                "Destination receipt confirmed",
                request == null ? Map.of() : Map.of("comments", request.comments() == null ? "" : request.comments()));
        return transfer;
    }

    @PostMapping("/dispatches")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a dispatch record against an approved sales order (distribution:manage)")
    public ConsignmentDtos.ConsignmentResponse createDispatch(
            @Valid @RequestBody ConsignmentDtos.CreateConsignmentRequest request) {
        return consignments.create(request);
    }

    @PatchMapping("/deliveries/{id}")
    @Operation(summary = "Record a delivery outcome against a consignment dispatch (distribution:deliver)")
    public DeliveryDtos.AttemptResponse recordDeliveryOutcome(@PathVariable Long id,
            @Valid @RequestBody DeliveryDtos.CreateAttemptRequest request) {
        return deliveries.recordAttempt(id, request);
    }
}
