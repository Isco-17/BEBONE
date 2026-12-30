package com.bebone.inventory;

import com.bebone.audit.AuditService;
import com.bebone.catalog.InventoryUomService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.locations.StorageLocation;
import com.bebone.locations.StorageLocationRepository;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class StockOperationService {
    private final StockLedgerService ledger;
    private final StockMovementRepository movements;
    private final StockBalanceRepository balances;
    private final StockTransferRepository transfers;
    private final StockCountRepository counts;
    private final ProductRepository products;
    private final ProductService productService;
    private final WarehouseRepository warehouses;
    private final StorageLocationRepository storageLocations;
    private final PermissionGuard permissions;
    private final IdempotencyService idempotency;
    private final AuditService auditService;
    private final UnitOfMeasureRepository units;
    private final UserRepository users;
    private final LotService lots;
    private final InventoryUomService uomService;
    private final InventoryApprovalService approvals;

    public StockOperationService(StockLedgerService ledger, StockMovementRepository movements,
                                 StockBalanceRepository balances, StockTransferRepository transfers,
                                 StockCountRepository counts, ProductRepository products,
                                 ProductService productService, WarehouseRepository warehouses,
                                 StorageLocationRepository storageLocations, PermissionGuard permissions,
                                 IdempotencyService idempotency, AuditService auditService,
                                 UnitOfMeasureRepository units, UserRepository users,
                                 LotService lots, InventoryUomService uomService,
                                 InventoryApprovalService approvals) {
        this.ledger = ledger;
        this.movements = movements;
        this.balances = balances;
        this.transfers = transfers;
        this.counts = counts;
        this.products = products;
        this.productService = productService;
        this.warehouses = warehouses;
        this.storageLocations = storageLocations;
        this.permissions = permissions;
        this.idempotency = idempotency;
        this.auditService = auditService;
        this.units = units;
        this.users = users;
        this.lots = lots;
        this.uomService = uomService;
        this.approvals = approvals;
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postReceipt(InventoryDtos.StockMovementRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        BigDecimal baseQuantity = uomService.toBaseQuantity(product.getId(), request.uomId(), quantity);
        Long lotId = lots.resolveInboundLot(product.getId(), request.warehouseId(),
                request.lotId(), request.lotNumber(), request.expiryDate());
        StockMovement movement = ledger.post(newPosting(StockMovement.Type.RECEIPT, product.getId(),
                request.warehouseId(), baseQuantity, trim(request.sourceReference()), trim(request.reason()),
                lotId, request.uomId(), quantity, request.storageLocationId(),
                StockMovement.Status.POSTED, null));
        idempotency.register(key, "RECEIPT", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.MovementResponse postOpeningBalance(InventoryDtos.OpeningBalanceRequest request,
                                                             String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        BigDecimal baseQuantity = uomService.toBaseQuantity(product.getId(), request.uomId(), quantity);
        Long lotId = lots.resolveInboundLot(product.getId(), request.warehouseId(),
                request.lotId(), request.lotNumber(), request.expiryDate());
        StockMovement movement = ledger.post(newPosting(StockMovement.Type.OPENING_BALANCE, product.getId(),
                request.warehouseId(), baseQuantity, trim(request.sourceReference()), trim(request.reason()),
                lotId, request.uomId(), quantity, request.storageLocationId(),
                StockMovement.Status.POSTED, null));
        auditService.record("OPENING_BALANCE_POSTED", "STOCK_MOVEMENT", movement.getReference(),
                "Controlled opening balance posted", Map.of(
                        "productId", product.getId(), "warehouseId", request.warehouseId(),
                        "sourceReference", trim(request.sourceReference())));
        idempotency.register(key, "OPENING_BALANCE", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postIssue(InventoryDtos.StockMovementRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        BigDecimal baseQuantity = uomService.toBaseQuantity(product.getId(), request.uomId(), quantity);
        List<StockLedgerService.BalanceKey> keys = lots.outboundBalanceKeys(
                product.getId(), request.warehouseId(), request.lotId());
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);
        List<StockLedgerService.Posting> postings = planOutbound(StockMovement.Type.ISSUE,
                product.getId(), request.warehouseId(), baseQuantity, request.lotId(),
                trim(request.sourceReference()), trim(request.reason()), request.uomId(), quantity,
                request.storageLocationId(), locked);
        StockMovement first = null;
        for (StockLedgerService.Posting posting : postings) {
            StockMovement posted = ledger.post(posting, locked);
            if (first == null) first = posted;
        }
        idempotency.register(key, "ISSUE", request, first.getReference());
        return toResponse(first, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.TransferResponse postTransfer(InventoryDtos.TransferRequest request, String key) {
        validateTransferWarehouses(request.sourceWarehouseId(), request.destinationWarehouseId());
        StockTransfer transfer = buildTransfer(request, StockTransfer.Status.POSTED, actorId());
        StockTransfer saved = transfers.saveAndFlush(transfer);
        executeTransfer(saved);
        idempotency.register(key, "TRANSFER", request, saved.getReference());
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.TransferResponse createTransferRequest(InventoryDtos.TransferRequest request,
                                                                String key) {
        validateTransferWarehouses(request.sourceWarehouseId(), request.destinationWarehouseId());
        StockTransfer saved = transfers.saveAndFlush(buildTransfer(request, StockTransfer.Status.DRAFT, actorId()));
        approvals.record("STOCK_TRANSFER", saved.getId(), saved.getReference(), "CREATED",
                actorId(), trim(request.reason()));
        auditService.record("STOCK_TRANSFER_CREATED", "STOCK_TRANSFER", saved.getReference(),
                "Stock transfer request created", Map.of("reference", saved.getReference(),
                        "sourceWarehouseId", request.sourceWarehouseId(),
                        "destinationWarehouseId", request.destinationWarehouseId()));
        idempotency.register(key, "TRANSFER_CREATE", request, saved.getReference());
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.TransferResponse submitTransfer(Long id) {
        StockTransfer transfer = requireTransfer(id);
        validateTransferWarehouses(transfer.getSourceWarehouseId(), transfer.getDestinationWarehouseId());
        if (transfer.getStatus() != StockTransfer.Status.DRAFT) {
            throw new ConflictException("Only draft transfers can be submitted");
        }
        transfer.submit();
        approvals.record("STOCK_TRANSFER", transfer.getId(), transfer.getReference(),
                "SUBMITTED", actorId(), null);
        return toResponse(transfer);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.TransferResponse approveTransfer(Long id, InventoryDtos.ApprovalDecisionRequest request) {
        StockTransfer transfer = requireTransfer(id);
        requireSeparationOfDuties(transfer.getRequestedBy(), "transfer");
        validateTransferWarehouses(transfer.getSourceWarehouseId(), transfer.getDestinationWarehouseId());
        if (transfer.getStatus() != StockTransfer.Status.PENDING_APPROVAL) {
            throw new ConflictException("Transfer must be submitted before approval");
        }
        executeTransfer(transfer);
        String comments = request == null ? null : trim(request.comments());
        transfer.post(actorId(), comments);
        approvals.record("STOCK_TRANSFER", transfer.getId(), transfer.getReference(),
                "APPROVED", actorId(), comments);
        return toResponse(transfer);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.TransferResponse rejectTransfer(Long id, InventoryDtos.ApprovalDecisionRequest request) {
        StockTransfer transfer = requireTransfer(id);
        requireSeparationOfDuties(transfer.getRequestedBy(), "transfer");
        validateTransferWarehouses(transfer.getSourceWarehouseId(), transfer.getDestinationWarehouseId());
        if (transfer.getStatus() != StockTransfer.Status.PENDING_APPROVAL) {
            throw new ConflictException("Only submitted transfers can be rejected");
        }
        String reason = requireReason(request == null ? null : request.comments());
        transfer.reject(actorId(), reason);
        approvals.record("STOCK_TRANSFER", transfer.getId(), transfer.getReference(),
                "REJECTED", actorId(), reason);
        return toResponse(transfer);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.TransferResponse cancelTransfer(Long id, InventoryDtos.ApprovalDecisionRequest request) {
        StockTransfer transfer = requireTransfer(id);
        validateTransferWarehouses(transfer.getSourceWarehouseId(), transfer.getDestinationWarehouseId());
        if (transfer.getStatus() != StockTransfer.Status.DRAFT
                && transfer.getStatus() != StockTransfer.Status.PENDING_APPROVAL) {
            throw new ConflictException("Only draft or submitted transfers can be cancelled");
        }
        transfer.cancel();
        approvals.record("STOCK_TRANSFER", transfer.getId(), transfer.getReference(),
                "CANCELLED", actorId(), request == null ? null : trim(request.comments()));
        return toResponse(transfer);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postReturn(InventoryDtos.ReturnRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        BigDecimal baseQuantity = uomService.toBaseQuantity(product.getId(), request.uomId(), quantity);
        boolean sellable = request.condition() == InventoryDtos.ReturnRequest.ReturnCondition.SELLABLE;
        StockMovement.Status status = sellable ? StockMovement.Status.POSTED : StockMovement.Status.QUARANTINED;
        Long lotId = lots.resolveInboundLot(product.getId(), request.warehouseId(),
                request.lotId(), request.lotNumber(), request.expiryDate());
        StockMovement movement = ledger.post(newPosting(StockMovement.Type.RETURN, product.getId(),
                request.warehouseId(), baseQuantity, trim(request.sourceReference()), trim(request.reason()),
                lotId, request.uomId(), quantity, request.storageLocationId(),
                status, request.condition().name()));
        idempotency.register(key, "RETURN", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.MovementResponse postAdjustment(InventoryDtos.AdjustmentRequest request, String key) {
        BigDecimal delta = QuantityRules.requireNonZero(request.quantityDelta(), "quantityDelta");
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        Product product = requireActiveProduct(request.productId());
        BigDecimal absolute = delta.abs();
        BigDecimal baseAbsolute = uomService.toBaseQuantity(product.getId(), request.uomId(), absolute);
        Long lotId;
        StockMovement first;
        if (delta.signum() > 0) {
            lotId = lots.resolveInboundLot(product.getId(), request.warehouseId(),
                    request.lotId(), request.lotNumber(), request.expiryDate());
            first = ledger.post(newPosting(StockMovement.Type.ADJUSTMENT, product.getId(),
                    request.warehouseId(), baseAbsolute, trim(request.sourceReference()),
                    trim(request.reason()), lotId, request.uomId(), absolute, null,
                    StockMovement.Status.POSTED, null));
        } else {
            List<StockLedgerService.BalanceKey> keys = lots.outboundBalanceKeys(
                    product.getId(), request.warehouseId(), request.lotId());
            Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);
            List<StockLedgerService.Posting> postings = planOutbound(StockMovement.Type.ADJUSTMENT,
                    product.getId(), request.warehouseId(), baseAbsolute, request.lotId(),
                    trim(request.sourceReference()), trim(request.reason()), request.uomId(),
                    absolute, null, locked);
            first = null;
            for (StockLedgerService.Posting posting : postings) {
                StockMovement posted = ledger.post(posting, locked);
                if (first == null) first = posted;
            }
        }
        idempotency.register(key, "ADJUSTMENT", request, first.getReference());
        return toResponse(first, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.MovementResponse reverseMovement(Long id, InventoryDtos.ReversalRequest request,
                                                          String key) {
        StockMovement original = movements.findById(id)
                .orElseThrow(() -> new NotFoundException("Stock movement not found"));
        if (original.getStatus() != StockMovement.Status.POSTED) {
            throw new ConflictException("Only posted movements can be reversed");
        }
        if (original.getMovementType() == StockMovement.Type.REVERSAL
                || movements.existsByReversalOfId(original.getId())) {
            throw new ConflictException("Movement has already been reversed");
        }
        requireOperateWarehouse(original.getWarehouseId());
        List<StockMovement> toReverse = new ArrayList<>();
        if (original.getTransferId() != null
                && (original.getMovementType() == StockMovement.Type.TRANSFER_OUT
                || original.getMovementType() == StockMovement.Type.TRANSFER_IN)) {
            List<StockMovement> legs = movements.findByTransferIdAndStatus(
                    original.getTransferId(), StockMovement.Status.POSTED);
            for (StockMovement leg : legs) {
                if (leg.getMovementType() != StockMovement.Type.TRANSFER_OUT
                        && leg.getMovementType() != StockMovement.Type.TRANSFER_IN) continue;
                if (leg.getMovementType() == StockMovement.Type.REVERSAL
                        || movements.existsByReversalOfId(leg.getId())) {
                    throw new ConflictException("Transfer has already been reversed");
                }
                toReverse.add(leg);
            }
            if (toReverse.size() < 2) {
                throw new ConflictException("Transfer legs cannot be reversed independently");
            }
        } else {
            toReverse.add(original);
        }
        List<StockLedgerService.BalanceKey> keys = toReverse.stream()
                .map(m -> new StockLedgerService.BalanceKey(
                        m.getProductId(), m.getWarehouseId(), m.getLotId()))
                .toList();
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);
        StockMovement reversalOfRequested = null;
        for (StockMovement leg : toReverse) {
            StockLedgerService.Posting posting = StockLedgerService.Posting.of(
                            StockMovement.Type.REVERSAL, leg.getProductId(), leg.getWarehouseId(),
                            leg.getQuantityDelta().negate(), leg.getBaseUomId(),
                            trim(request.sourceReference()), trim(request.reason()))
                    .withReversalOf(leg.getId())
                    .withLotId(leg.getLotId());
            if (leg.getTransferId() != null) posting = posting.withTransferId(leg.getTransferId());
            if (leg.getStorageLocationId() != null) posting = posting.withStorageLocationId(leg.getStorageLocationId());
            if (leg.getSourceUomId() != null) posting = posting.withSourceUnit(leg.getSourceUomId(), leg.getSourceQuantity());
            StockMovement reversal = ledger.post(posting, locked);
            if (leg.getId().equals(original.getId())) reversalOfRequested = reversal;
        }
        auditService.record("STOCK_MOVEMENT_REVERSED", "STOCK_MOVEMENT", original.getReference(),
                "Posted movement reversed", Map.of("originalMovementId", original.getId(),
                        "reversalReference", reversalOfRequested.getReference(),
                        "reason", trim(request.reason()),
                        "reversedLegs", toReverse.size()));
        idempotency.register(key, "REVERSAL", request, reversalOfRequested.getReference());
        return toResponse(reversalOfRequested, null, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.CountResponse createCount(InventoryDtos.CreateCountRequest request, String key) {
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        Set<String> lineKeys = new HashSet<>();
        Map<String, BigDecimal> currentBalances = balances.findByWarehouseId(request.warehouseId()).stream()
                .collect(Collectors.toMap(b -> b.getProductId() + ":" + b.getLotId(),
                        StockBalance::getQuantityOnHand));
        StockCount count = new StockCount(ledger.generateReference(StockMovement.Type.COUNT_VARIANCE),
                request.warehouseId(), trim(request.sourceReference()), trim(request.notes()),
                actorId(), request.countDate());
        for (InventoryDtos.CountLineRequest line : request.lines()) {
            QuantityRules.requireNonNegative(line.countedQuantity(), "countedQuantity");
            Product product = requireActiveProduct(line.productId());
            Long lotId = resolveCountLot(product, request.warehouseId(), line);
            String keyText = line.productId() + ":" + lotId;
            if (!lineKeys.add(keyText)) {
                throw new IllegalArgumentException("Duplicate product/lot in count lines: " + keyText);
            }
            BigDecimal expected = currentBalances.getOrDefault(keyText, BigDecimal.ZERO);
            count.addLine(new StockCountLine(line.productId(), expected, line.countedQuantity(),
                    lotId, trim(line.varianceReason())));
        }
        StockCount saved = counts.saveAndFlush(count);
        auditService.record("STOCK_COUNT_CREATED", "STOCK_COUNT", saved.getReference(),
                "Stock count created", Map.of("warehouseId", request.warehouseId(),
                        "lines", saved.getLines().size()));
        idempotency.register(key, "COUNT_CREATE", request, saved.getReference());
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.CountResponse submitCount(Long id) {
        StockCount count = requireCount(id);
        requireOperateWarehouse(count.getWarehouseId());
        if (count.getStatus() != StockCount.Status.DRAFT) {
            throw new ConflictException("Only draft stock counts can be submitted");
        }
        count.submit();
        approvals.record("STOCK_COUNT", count.getId(), count.getReference(),
                "SUBMITTED", actorId(), null);
        auditService.record("STOCK_COUNT_SUBMITTED", "STOCK_COUNT", count.getReference(),
                "Stock count submitted for approval", Map.of("warehouseId", count.getWarehouseId()));
        return toResponse(count);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.CountResponse postCount(Long id, InventoryDtos.ApprovalDecisionRequest decision,
                                                 String key) {
        StockCount count = requireCount(id);
        requireOperateWarehouse(count.getWarehouseId());
        requireSeparationOfDuties(count.getCountedBy(), "stock count");
        if (count.getStatus() != StockCount.Status.SUBMITTED) {
            throw new ConflictException("Stock count must be submitted before posting variances");
        }
        List<StockLedgerService.BalanceKey> keys = count.getLines().stream()
                .map(line -> new StockLedgerService.BalanceKey(
                        line.getProductId(), count.getWarehouseId(), line.getLotId()))
                .toList();
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);

        List<StockCountLine> varianceLines = count.getLines().stream()
                .filter(line -> line.getVarianceQuantity().compareTo(BigDecimal.ZERO) != 0)
                .toList();
        for (StockCountLine line : varianceLines) {
            StockBalance balance = locked.get(new StockLedgerService.BalanceKey(
                    line.getProductId(), count.getWarehouseId(), line.getLotId()));
            BigDecimal resulting = balance.getQuantityOnHand().add(line.getVarianceQuantity());
            if (resulting.compareTo(BigDecimal.ZERO) < 0) {
                throw new com.bebone.common.InsufficientStockException(
                        "Count variance would create negative stock for product "
                                + line.getProductId() + " in warehouse " + count.getWarehouseId());
            }
        }
        for (StockCountLine line : varianceLines) {
            Product product = products.findById(line.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found"));
            String reason = line.getVarianceReason() != null ? line.getVarianceReason()
                    : "Stock count " + count.getReference() + " variance";
            StockMovement movement = ledger.post(StockLedgerService.Posting.of(
                            StockMovement.Type.COUNT_VARIANCE, line.getProductId(), count.getWarehouseId(),
                            line.getVarianceQuantity(), product.getBaseUomId(),
                            count.getSourceReference(), reason)
                    .withLotId(line.getLotId()), locked);
            line.setPostedMovementId(movement.getId());
        }
        String comments = decision == null ? null : trim(decision.comments());
        count.post(actorId(), comments);
        approvals.record("STOCK_COUNT", count.getId(), count.getReference(),
                "APPROVED", actorId(), comments);
        auditService.record("STOCK_COUNT_POSTED", "STOCK_COUNT", count.getReference(),
                "Stock count variances posted", Map.of("warehouseId", count.getWarehouseId(),
                        "approvedBy", actorId(), "variances", varianceLines.size()));
        idempotency.register(key, "COUNT_POST", Map.of("countId", id), count.getReference());
        return toResponse(count);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.CountResponse rejectCount(Long id, InventoryDtos.ApprovalDecisionRequest request) {
        StockCount count = requireCount(id);
        requireOperateWarehouse(count.getWarehouseId());
        requireSeparationOfDuties(count.getCountedBy(), "stock count");
        if (count.getStatus() != StockCount.Status.SUBMITTED) {
            throw new ConflictException("Only submitted stock counts can be rejected");
        }
        String reason = requireReason(request == null ? null : request.comments());
        count.reject(actorId(), reason);
        approvals.record("STOCK_COUNT", count.getId(), count.getReference(),
                "REJECTED", actorId(), reason);
        return toResponse(count);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.CountResponse cancelCount(Long id, InventoryDtos.ApprovalDecisionRequest request) {
        StockCount count = requireCount(id);
        requireOperateWarehouse(count.getWarehouseId());
        if (count.getStatus() != StockCount.Status.DRAFT
                && count.getStatus() != StockCount.Status.SUBMITTED) {
            throw new ConflictException("Only draft or submitted stock counts can be cancelled");
        }
        count.cancel();
        approvals.record("STOCK_COUNT", count.getId(), count.getReference(),
                "CANCELLED", actorId(), request == null ? null : trim(request.comments()));
        return toResponse(count);
    }

    public InventoryDtos.MovementResponse toResponse(StockMovement movement) {
        return toResponse(movement, null, null);
    }

    public InventoryDtos.MovementResponse toResponse(StockMovement movement, Product cachedProduct,
                                                     String cachedUsername) {
        Product product = cachedProduct != null ? cachedProduct : products.findById(movement.getProductId()).orElse(null);
        String username = cachedUsername != null ? cachedUsername : usernameById(movement.getCreatedBy());
        InventoryDtos.LotResponse lot = movement.getLotId() == null ? null : lots.getLot(movement.getLotId());
        return new InventoryDtos.MovementResponse(
                movement.getId(), movement.getReference(), movement.getMovementType(),
                movement.getProductId(), product == null ? null : product.getSku(),
                product == null ? null : product.getName(),
                movement.getWarehouseId(), warehouseCode(movement.getWarehouseId()),
                movement.getQuantityDelta(), uomCode(movement.getBaseUomId()),
                movement.getSourceReference(), movement.getReason(), movement.getStatus(),
                movement.getDisposition(), username, movement.getCreatedAt(),
                movement.getReversalOfId(), movement.getTransferId(), movement.getStorageLocationId(),
                movement.getLotId(), lot == null ? null : lot.lotNumber(),
                lot == null ? null : lot.expiryDate(),
                movement.getSourceUomId(), movement.getSourceQuantity());
    }

    public InventoryDtos.TransferResponse toResponse(StockTransfer transfer) {
        List<InventoryDtos.TransferLineResponse> lines = transfer.getLines().stream()
                .map(line -> InventoryDtos.TransferLineResponse.from(line, productSku(line.getProductId()),
                        uomCode(line.getBaseUomId())))
                .toList();
        return new InventoryDtos.TransferResponse(transfer.getId(), transfer.getReference(),
                transfer.getSourceWarehouseId(), transfer.getDestinationWarehouseId(), transfer.getStatus(),
                lines, transfer.getSourceReference(), transfer.getReason(),
                usernameById(transfer.getRequestedBy()), usernameById(transfer.getApprovedBy()),
                transfer.getPostedAt(), transfer.getApprovalComments(), transfer.getSubmittedAt(),
                transfer.getApprovedAt(), usernameById(transfer.getRejectedBy()),
                transfer.getRejectionReason());
    }

    public InventoryDtos.CountResponse toResponse(StockCount count) {
        List<InventoryDtos.CountLineResponse> lines = count.getLines().stream()
                .map(line -> InventoryDtos.CountLineResponse.from(line, productSku(line.getProductId())))
                .toList();
        return new InventoryDtos.CountResponse(count.getId(), count.getReference(), count.getWarehouseId(),
                count.getStatus(), usernameById(count.getCountedBy()), usernameById(count.getApprovedBy()),
                count.getCountDate(), count.getPostedAt(), count.getSourceReference(), count.getNotes(), lines,
                count.getApprovalComments(), usernameById(count.getRejectedBy()), count.getRejectionReason());
    }

    private StockTransfer buildTransfer(InventoryDtos.TransferRequest request, StockTransfer.Status status,
                                        Long requestedBy) {
        StockTransfer transfer = new StockTransfer(ledger.generateReference(StockMovement.Type.TRANSFER_OUT),
                request.sourceWarehouseId(), request.destinationWarehouseId(),
                trim(request.sourceReference()), trim(request.reason()), requestedBy, status);
        Set<Long> productIds = new HashSet<>();
        for (InventoryDtos.TransferLineRequest line : request.lines()) {
            QuantityRules.requirePositive(line.quantity(), "quantity");
            if (!productIds.add(line.productId())) {
                throw new IllegalArgumentException("Duplicate product in transfer lines: " + line.productId());
            }
            Product product = requireActiveProduct(line.productId());
            BigDecimal baseQuantity = uomService.toBaseQuantity(product.getId(), line.uomId(), line.quantity());
            Long lotId = line.lotId() != null
                    ? lots.requireActiveLot(line.lotId(), product.getId(), request.sourceWarehouseId())
                    : lots.findLotId(product.getId(), request.sourceWarehouseId(), line.lotNumber());
            transfer.addLine(new StockTransferLine(product.getId(), baseQuantity, product.getBaseUomId(),
                    lotId, line.uomId(), line.quantity()));
        }
        return transfer;
    }

    private void executeTransfer(StockTransfer transfer) {
        List<StockLedgerService.BalanceKey> keys = new ArrayList<>();
        for (StockTransferLine line : transfer.getLines()) {
            keys.addAll(lots.outboundBalanceKeys(line.getProductId(),
                    transfer.getSourceWarehouseId(), line.getLotId()));
        }
        Map<StockLedgerService.BalanceKey, StockBalance> sourceLocked = ledger.lockBalances(keys);
        List<TransferLeg> legs = new ArrayList<>();
        for (StockTransferLine line : transfer.getLines()) {
            Product product = products.findById(line.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found"));
            List<LotService.LotAllocation> allocations = lots.allocateOutbound(product.getId(),
                    transfer.getSourceWarehouseId(), line.getLotId(), line.getQuantity(), sourceLocked);
            boolean first = true;
            for (LotService.LotAllocation allocation : allocations) {
                Long sourceLotId = allocation.lotId();
                Long destinationLotId = null;
                if (sourceLotId != null) {
                    InventoryDtos.LotResponse sourceLot = lots.getLot(sourceLotId);
                    destinationLotId = lots.resolveInboundLot(product.getId(),
                            transfer.getDestinationWarehouseId(), null,
                            sourceLot.lotNumber(), sourceLot.expiryDate());
                    keys.add(new StockLedgerService.BalanceKey(product.getId(),
                            transfer.getDestinationWarehouseId(), destinationLotId));
                } else {
                    keys.add(new StockLedgerService.BalanceKey(product.getId(),
                            transfer.getDestinationWarehouseId(), null));
                }
                legs.add(new TransferLeg(product.getId(), allocation.quantity(), sourceLotId,
                        destinationLotId, first ? line.getUomId() : null,
                        first ? line.getSourceQuantity() : null));
                if (first && line.getLotId() == null) line.setLotId(sourceLotId);
                first = false;
            }
        }
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);
        for (TransferLeg leg : legs) {
            ledger.post(newPosting(StockMovement.Type.TRANSFER_OUT, leg.productId(),
                    transfer.getSourceWarehouseId(), leg.quantity().negate(),
                    transfer.getSourceReference(), transfer.getReason(), leg.sourceLotId(),
                    leg.sourceUomId(), leg.sourceQuantity(), null, StockMovement.Status.POSTED, null)
                    .withTransferId(transfer.getId()), locked);
            ledger.post(newPosting(StockMovement.Type.TRANSFER_IN, leg.productId(),
                    transfer.getDestinationWarehouseId(), leg.quantity(),
                    transfer.getSourceReference(), transfer.getReason(), leg.destinationLotId(),
                    leg.sourceUomId(), leg.sourceQuantity(), null, StockMovement.Status.POSTED, null)
                    .withTransferId(transfer.getId()), locked);
        }
        auditService.record("STOCK_TRANSFER_POSTED", "STOCK_TRANSFER", transfer.getReference(),
                "Warehouse transfer posted", Map.of("sourceWarehouseId", transfer.getSourceWarehouseId(),
                        "destinationWarehouseId", transfer.getDestinationWarehouseId(),
                        "lines", transfer.getLines().size(), "reference", transfer.getReference()));
    }

    private record TransferLeg(Long productId, BigDecimal quantity, Long sourceLotId,
                               Long destinationLotId, Long sourceUomId, BigDecimal sourceQuantity) {}

    private List<StockLedgerService.Posting> planOutbound(StockMovement.Type type, Long productId,
                                                          Long warehouseId, BigDecimal baseQuantity,
                                                          Long requestedLotId, String sourceReference,
                                                          String reason, Long uomId, BigDecimal sourceQuantity,
                                                          Long storageLocationId,
                                                          Map<StockLedgerService.BalanceKey, StockBalance> locked) {
        List<LotService.LotAllocation> allocations = lots.allocateOutbound(
                productId, warehouseId, requestedLotId, baseQuantity, locked);
        List<StockLedgerService.Posting> postings = new ArrayList<>();
        boolean first = true;
        for (LotService.LotAllocation allocation : allocations) {
            postings.add(newPosting(type, productId, warehouseId, allocation.quantity().negate(),
                    sourceReference, reason, allocation.lotId(),
                    first ? uomId : null, first ? sourceQuantity : null, storageLocationId,
                    StockMovement.Status.POSTED, null));
            first = false;
        }
        return postings;
    }

    private StockLedgerService.Posting newPosting(StockMovement.Type type, Long productId, Long warehouseId,
                                                  BigDecimal quantity, String sourceReference, String reason,
                                                  Long lotId, Long uomId, BigDecimal sourceQuantity,
                                                  Long storageLocationId, StockMovement.Status status,
                                                  String disposition) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        StockLedgerService.Posting posting = StockLedgerService.Posting.of(type, productId, warehouseId,
                        quantity, product.getBaseUomId(), sourceReference, reason)
                .withLotId(lotId);
        if (storageLocationId != null) posting = posting.withStorageLocationId(storageLocationId);
        if (status != StockMovement.Status.POSTED) posting = posting.withStatus(status);
        if (disposition != null) posting = posting.withDisposition(disposition);
        if (uomId != null && sourceQuantity != null) posting = posting.withSourceUnit(uomId, sourceQuantity);
        return posting;
    }

    private Long resolveCountLot(Product product, Long warehouseId, InventoryDtos.CountLineRequest line) {
        if (product.getTrackingPolicy() == Product.TrackingPolicy.NONE) {
            if (line.lotId() != null || trim(line.lotNumber()) != null || line.expiryDate() != null) {
                throw new IllegalArgumentException("Lot details are not allowed for products without lot tracking");
            }
            return null;
        }
        if (line.lotId() != null) {
            return lots.requireActiveLot(line.lotId(), product.getId(), warehouseId);
        }
        if (trim(line.lotNumber()) != null) {
            Long found = lots.findLotId(product.getId(), warehouseId, line.lotNumber());
            if (found != null) return lots.requireActiveLot(found, product.getId(), warehouseId);
        }
        throw new IllegalArgumentException("Lot number or lotId is required for count of tracked product "
                + product.getSku());
    }

    private void validateTransferWarehouses(Long sourceWarehouseId, Long destinationWarehouseId) {
        if (Objects.equals(sourceWarehouseId, destinationWarehouseId)) {
            throw new IllegalArgumentException("Source and destination warehouses must be different");
        }
        requireOperateWarehouse(sourceWarehouseId);
        requireOperateWarehouse(destinationWarehouseId);
        requireWarehouseActive(sourceWarehouseId);
        requireWarehouseActive(destinationWarehouseId);
    }

    private void requireOperateWarehouse(Long id) {
        Warehouse warehouse = warehouses.findById(id)
                .orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!permissions.canOperateWarehouse(id)) {
            throw new ForbiddenException("You do not have operating access to warehouse " + warehouse.getCode());
        }
    }

    private void requireWarehouseActive(Long id) {
        if (!warehouses.findById(id).orElseThrow(() -> new NotFoundException("Warehouse not found")).isActive()) {
            throw new ConflictException("Inactive warehouse cannot be used for new stock operations");
        }
    }

    private void requireActiveStorageLocation(Long warehouseId, Long storageLocationId) {
        if (storageLocationId == null) return;
        StorageLocation location = storageLocations.findById(storageLocationId)
                .orElseThrow(() -> new NotFoundException("Storage location not found"));
        if (!location.getWarehouseId().equals(warehouseId)) {
            throw new IllegalArgumentException("Storage location does not belong to the specified warehouse");
        }
        if (!location.isActive()) throw new ConflictException("Inactive storage location cannot be used");
    }

    private Product requireActiveProduct(Long id) {
        productService.assertActiveForNewTransaction(id);
        return products.findById(id).orElseThrow(() -> new NotFoundException("Product not found"));
    }

    private StockTransfer requireTransfer(Long id) {
        return transfers.findById(id).orElseThrow(() -> new NotFoundException("Stock transfer not found"));
    }

    private StockCount requireCount(Long id) {
        return counts.findById(id).orElseThrow(() -> new NotFoundException("Stock count not found"));
    }

    private void requireSeparationOfDuties(Long creatorId, String entity) {
        Long actor = actorId();
        if (Objects.equals(creatorId, actor)) {
            throw new ForbiddenException("The requester of a " + entity + " cannot approve it");
        }
    }

    private String requireReason(String value) {
        String trimmed = trim(value);
        if (trimmed == null) throw new IllegalArgumentException("A reason or comment is required");
        return trimmed;
    }

    private Long actorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails user) return user.userId();
        throw new ForbiddenException("Authentication required");
    }

    private String usernameById(Long userId) {
        if (userId == null) return null;
        return users.findById(userId).map(com.bebone.users.User::getUsername).orElse(null);
    }

    private String productSku(Long productId) {
        return products.findById(productId).map(Product::getSku).orElse(null);
    }

    private String uomCode(Long uomId) {
        return units.findById(uomId).map(com.bebone.catalog.UnitOfMeasure::getCode).orElse(null);
    }

    private String warehouseCode(Long warehouseId) {
        return warehouses.findById(warehouseId).map(Warehouse::getCode).orElse(null);
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
