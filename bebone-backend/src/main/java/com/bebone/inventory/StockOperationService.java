package com.bebone.inventory;

import com.bebone.audit.AuditService;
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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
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

    public StockOperationService(StockLedgerService ledger, StockMovementRepository movements,
                                 StockBalanceRepository balances, StockTransferRepository transfers,
                                 StockCountRepository counts, ProductRepository products,
                                 ProductService productService, WarehouseRepository warehouses,
                                 StorageLocationRepository storageLocations, PermissionGuard permissions,
                                 IdempotencyService idempotency, AuditService auditService,
                                 UnitOfMeasureRepository units, UserRepository users) {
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
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postReceipt(InventoryDtos.StockMovementRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        StockMovement movement = ledger.post(StockLedgerService.Posting
                .of(StockMovement.Type.RECEIPT, product.getId(), request.warehouseId(), quantity,
                        product.getBaseUomId(), trim(request.sourceReference()), trim(request.reason()))
                .withStorageLocationId(request.storageLocationId()));
        idempotency.register(key, "RECEIPT", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postIssue(InventoryDtos.StockMovementRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        requireActiveStorageLocation(request.warehouseId(), request.storageLocationId());
        Product product = requireActiveProduct(request.productId());
        StockMovement movement = ledger.post(StockLedgerService.Posting
                .of(StockMovement.Type.ISSUE, product.getId(), request.warehouseId(), quantity.negate(),
                        product.getBaseUomId(), trim(request.sourceReference()), trim(request.reason()))
                .withStorageLocationId(request.storageLocationId()));
        idempotency.register(key, "ISSUE", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.TransferResponse postTransfer(InventoryDtos.TransferRequest request, String key) {
        if (Objects.equals(request.sourceWarehouseId(), request.destinationWarehouseId())) {
            throw new IllegalArgumentException("Source and destination warehouses must be different");
        }
        requireOperateWarehouse(request.sourceWarehouseId());
        requireOperateWarehouse(request.destinationWarehouseId());
        requireWarehouseActive(request.sourceWarehouseId());
        requireWarehouseActive(request.destinationWarehouseId());

        Set<Long> productIds = new HashSet<>();
        Map<Long, Product> productMap = new LinkedHashMap<>();
        for (InventoryDtos.TransferLineRequest line : request.lines()) {
            QuantityRules.requirePositive(line.quantity(), "quantity");
            if (!productIds.add(line.productId())) {
                throw new IllegalArgumentException("Duplicate product in transfer lines: " + line.productId());
            }
            Product product = requireActiveProduct(line.productId());
            productMap.put(product.getId(), product);
        }

        List<StockLedgerService.BalanceKey> keys = new ArrayList<>();
        for (Long productId : productIds) {
            keys.add(new StockLedgerService.BalanceKey(productId, request.sourceWarehouseId()));
            keys.add(new StockLedgerService.BalanceKey(productId, request.destinationWarehouseId()));
        }
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);

        for (InventoryDtos.TransferLineRequest line : request.lines()) {
            StockBalance source = locked.get(new StockLedgerService.BalanceKey(
                    line.productId(), request.sourceWarehouseId()));
            if (source.getQuantityOnHand().compareTo(line.quantity()) < 0) {
                throw new com.bebone.common.InsufficientStockException("Insufficient stock for product "
                        + line.productId() + " in source warehouse " + request.sourceWarehouseId()
                        + ": available " + source.getQuantityOnHand().toPlainString()
                        + ", requested " + line.quantity().toPlainString());
            }
        }

        StockTransfer transfer = new StockTransfer(ledger.generateReference(StockMovement.Type.TRANSFER_OUT),
                request.sourceWarehouseId(), request.destinationWarehouseId(),
                trim(request.sourceReference()), trim(request.reason()), actorId());
        for (InventoryDtos.TransferLineRequest line : request.lines()) {
            transfer.addLine(new StockTransferLine(line.productId(), line.quantity(),
                    productMap.get(line.productId()).getBaseUomId()));
        }
        StockTransfer savedTransfer = transfers.saveAndFlush(transfer);

        for (InventoryDtos.TransferLineRequest line : request.lines()) {
            Product product = productMap.get(line.productId());
            ledger.post(StockLedgerService.Posting.of(StockMovement.Type.TRANSFER_OUT, product.getId(),
                            request.sourceWarehouseId(), line.quantity().negate(), product.getBaseUomId(),
                            trim(request.sourceReference()), trim(request.reason()))
                    .withTransferId(savedTransfer.getId()), locked);
            ledger.post(StockLedgerService.Posting.of(StockMovement.Type.TRANSFER_IN, product.getId(),
                            request.destinationWarehouseId(), line.quantity(), product.getBaseUomId(),
                            trim(request.sourceReference()), trim(request.reason()))
                    .withTransferId(savedTransfer.getId()), locked);
        }
        auditService.record("STOCK_TRANSFER_POSTED", "STOCK_TRANSFER", savedTransfer.getReference(),
                "Warehouse transfer posted", Map.of("sourceWarehouseId", request.sourceWarehouseId(),
                        "destinationWarehouseId", request.destinationWarehouseId(),
                        "lines", request.lines().size(), "reference", savedTransfer.getReference()));
        idempotency.register(key, "TRANSFER", request, savedTransfer.getReference());
        return toResponse(savedTransfer);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.MovementResponse postReturn(InventoryDtos.ReturnRequest request, String key) {
        BigDecimal quantity = QuantityRules.requirePositive(request.quantity(), "quantity");
        requireOperateWarehouse(request.warehouseId());
        Product product = requireActiveProduct(request.productId());
        boolean sellable = request.condition() == InventoryDtos.ReturnRequest.ReturnCondition.SELLABLE;
        StockMovement.Status status = sellable ? StockMovement.Status.POSTED : StockMovement.Status.QUARANTINED;
        StockMovement movement = ledger.post(StockLedgerService.Posting
                .of(StockMovement.Type.RETURN, product.getId(), request.warehouseId(), quantity,
                        product.getBaseUomId(), trim(request.sourceReference()), trim(request.reason()))
                .withStatus(status)
                .withDisposition(request.condition().name()));
        idempotency.register(key, "RETURN", request, movement.getReference());
        return toResponse(movement, product, null);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.MovementResponse postAdjustment(InventoryDtos.AdjustmentRequest request, String key) {
        BigDecimal delta = QuantityRules.requireNonZero(request.quantityDelta(), "quantityDelta");
        requireOperateWarehouse(request.warehouseId());
        Product product = requireActiveProduct(request.productId());
        StockMovement movement = ledger.post(StockLedgerService.Posting
                .of(StockMovement.Type.ADJUSTMENT, product.getId(), request.warehouseId(), delta,
                        product.getBaseUomId(), trim(request.sourceReference()), trim(request.reason())));
        idempotency.register(key, "ADJUSTMENT", request, movement.getReference());
        return toResponse(movement, product, null);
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
        StockMovement reversal = ledger.post(StockLedgerService.Posting
                .of(StockMovement.Type.REVERSAL, original.getProductId(), original.getWarehouseId(),
                        original.getQuantityDelta().negate(), original.getBaseUomId(),
                        trim(request.sourceReference()), trim(request.reason()))
                .withReversalOf(original.getId()));
        auditService.record("STOCK_MOVEMENT_REVERSED", "STOCK_MOVEMENT", original.getReference(),
                "Posted movement reversed", Map.of("originalMovementId", original.getId(),
                        "reversalReference", reversal.getReference(), "reason", trim(request.reason())));
        idempotency.register(key, "REVERSAL", request, reversal.getReference());
        return toResponse(reversal, null, null);
    }

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.CountResponse createCount(InventoryDtos.CreateCountRequest request, String key) {
        requireOperateWarehouse(request.warehouseId());
        requireWarehouseActive(request.warehouseId());
        Set<Long> productIds = new HashSet<>();
        Map<Long, BigDecimal> currentBalances = balances.findByWarehouseId(request.warehouseId()).stream()
                .collect(Collectors.toMap(StockBalance::getProductId, StockBalance::getQuantityOnHand));
        StockCount count = new StockCount(ledger.generateReference(StockMovement.Type.COUNT_VARIANCE),
                request.warehouseId(), trim(request.sourceReference()), trim(request.notes()),
                actorId(), request.countDate());
        for (InventoryDtos.CountLineRequest line : request.lines()) {
            QuantityRules.requireNonNegative(line.countedQuantity(), "countedQuantity");
            if (!productIds.add(line.productId())) {
                throw new IllegalArgumentException("Duplicate product in count lines: " + line.productId());
            }
            requireActiveProduct(line.productId());
            BigDecimal expected = currentBalances.getOrDefault(line.productId(), BigDecimal.ZERO);
            count.addLine(new StockCountLine(line.productId(), expected, line.countedQuantity()));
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
        auditService.record("STOCK_COUNT_SUBMITTED", "STOCK_COUNT", count.getReference(),
                "Stock count submitted for approval", Map.of("warehouseId", count.getWarehouseId()));
        return toResponse(count);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.CountResponse postCount(Long id, String key) {
        StockCount count = requireCount(id);
        requireOperateWarehouse(count.getWarehouseId());
        if (count.getStatus() != StockCount.Status.SUBMITTED) {
            throw new ConflictException("Stock count must be submitted before posting variances");
        }
        List<StockLedgerService.BalanceKey> keys = count.getLines().stream()
                .map(line -> new StockLedgerService.BalanceKey(line.getProductId(), count.getWarehouseId()))
                .toList();
        Map<StockLedgerService.BalanceKey, StockBalance> locked = ledger.lockBalances(keys);

        List<StockCountLine> varianceLines = count.getLines().stream()
                .filter(line -> line.getVarianceQuantity().compareTo(BigDecimal.ZERO) != 0)
                .toList();
        for (StockCountLine line : varianceLines) {
            StockBalance balance = locked.get(new StockLedgerService.BalanceKey(
                    line.getProductId(), count.getWarehouseId()));
            BigDecimal resulting = balance.getQuantityOnHand().add(line.getVarianceQuantity());
            if (resulting.compareTo(BigDecimal.ZERO) < 0) {
                throw new com.bebone.common.InsufficientStockException("Count variance would create negative stock for product "
                        + line.getProductId() + " in warehouse " + count.getWarehouseId());
            }
        }
        for (StockCountLine line : varianceLines) {
            Product product = products.findById(line.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found"));
            StockMovement movement = ledger.post(StockLedgerService.Posting
                    .of(StockMovement.Type.COUNT_VARIANCE, line.getProductId(), count.getWarehouseId(),
                            line.getVarianceQuantity(), product.getBaseUomId(),
                            count.getSourceReference(), "Stock count " + count.getReference() + " variance"),
                    locked);
            line.setPostedMovementId(movement.getId());
        }
        count.post(actorId());
        auditService.record("STOCK_COUNT_POSTED", "STOCK_COUNT", count.getReference(),
                "Stock count variances posted", Map.of("warehouseId", count.getWarehouseId(),
                        "approvedBy", actorId(), "variances", varianceLines.size()));
        idempotency.register(key, "COUNT_POST", Map.of("countId", id), count.getReference());
        return toResponse(count);
    }

    public InventoryDtos.MovementResponse toResponse(StockMovement movement, Product cachedProduct,
                                                     String cachedUsername) {
        Product product = cachedProduct != null ? cachedProduct : products.findById(movement.getProductId()).orElse(null);
        String username = cachedUsername != null ? cachedUsername : usernameById(movement.getCreatedBy());
        return new InventoryDtos.MovementResponse(
                movement.getId(), movement.getReference(), movement.getMovementType(),
                movement.getProductId(), product == null ? null : product.getSku(),
                product == null ? null : product.getName(),
                movement.getWarehouseId(), warehouseCode(movement.getWarehouseId()),
                movement.getQuantityDelta(), uomCode(movement.getBaseUomId()),
                movement.getSourceReference(), movement.getReason(), movement.getStatus(),
                movement.getDisposition(), username, movement.getCreatedAt(),
                movement.getReversalOfId(), movement.getTransferId(), movement.getStorageLocationId());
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
                transfer.getPostedAt());
    }

    public InventoryDtos.CountResponse toResponse(StockCount count) {
        List<InventoryDtos.CountLineResponse> lines = count.getLines().stream()
                .map(line -> InventoryDtos.CountLineResponse.from(line, productSku(line.getProductId())))
                .toList();
        return new InventoryDtos.CountResponse(count.getId(), count.getReference(), count.getWarehouseId(),
                count.getStatus(), usernameById(count.getCountedBy()), usernameById(count.getApprovedBy()),
                count.getCountDate(), count.getPostedAt(), count.getSourceReference(), count.getNotes(), lines);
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

    private StockCount requireCount(Long id) {
        return counts.findById(id).orElseThrow(() -> new NotFoundException("Stock count not found"));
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
