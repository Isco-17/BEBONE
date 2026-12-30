package com.bebone.inventory;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.InsufficientStockException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.security.PermissionGuard;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class LotService {
    private final InventoryLotRepository lots;
    private final StockBalanceRepository balances;
    private final ProductRepository products;
    private final PermissionGuard permissions;
    private final AuditService auditService;

    public LotService(InventoryLotRepository lots, StockBalanceRepository balances,
                      ProductRepository products, PermissionGuard permissions, AuditService auditService) {
        this.lots = lots;
        this.balances = balances;
        this.products = products;
        this.permissions = permissions;
        this.auditService = auditService;
    }

    public record LotAllocation(Long lotId, BigDecimal quantity) {}

    @PreAuthorize("@permissions.has('inventory:post')")
    public InventoryDtos.LotResponse createLot(InventoryDtos.CreateLotRequest request) {
        Product product = products.findById(request.productId())
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (product.getTrackingPolicy() == Product.TrackingPolicy.NONE) {
            throw new IllegalArgumentException("Lot cannot be created for a product without lot tracking");
        }
        if (!permissions.canOperateWarehouse(request.warehouseId())) {
            throw new ForbiddenException("You do not have operating access to this warehouse");
        }
        String number = normalize(request.lotNumber());
        if (number == null) throw new IllegalArgumentException("Lot number is required");
        if (product.getTrackingPolicy() == Product.TrackingPolicy.EXPIRY && request.expiryDate() == null) {
            throw new IllegalArgumentException("Expiry date is required for expiry-tracked products");
        }
        if (request.expiryDate() != null && !request.expiryDate().isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new IllegalArgumentException("Expiry date must be in the future");
        }
        if (lots.findByProductIdAndWarehouseIdAndLotNumberIgnoreCase(
                request.productId(), request.warehouseId(), number).isPresent()) {
            throw new ConflictException("Lot number already exists for this product and warehouse");
        }
        InventoryLot saved = lots.saveAndFlush(new InventoryLot(
                request.productId(), request.warehouseId(), number, request.expiryDate()));
        auditService.record("INVENTORY_LOT_CREATED", "INVENTORY_LOT", String.valueOf(saved.getId()),
                "Inventory lot created", Map.of("productId", saved.getProductId(),
                        "warehouseId", saved.getWarehouseId(), "lotNumber", saved.getLotNumber()));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    @Transactional(readOnly = true)
    public PageResponse<InventoryDtos.LotResponse> listLots(Long productId, Long warehouseId,
                                                            InventoryLot.Status status, String q,
                                                            Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<Long, Product> productMap = products.findAll().stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<InventoryDtos.LotResponse> items = lots.findAll().stream()
                .filter(l -> accessible.contains(l.getWarehouseId()))
                .filter(l -> productId == null || l.getProductId().equals(productId))
                .filter(l -> warehouseId == null || l.getWarehouseId().equals(warehouseId))
                .filter(l -> status == null || l.getStatus() == status)
                .filter(l -> q == null || q.isBlank() || l.getLotNumber().toLowerCase().contains(q.toLowerCase())
                        || (productMap.get(l.getProductId()) != null
                        && productMap.get(l.getProductId()).getSku().toLowerCase().contains(q.toLowerCase())))
                .map(l -> toResponse(l, productMap.get(l.getProductId())))
                .sorted(Comparator.comparing(InventoryDtos.LotResponse::expiryDate,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(InventoryDtos.LotResponse::lotNumber)
                        .thenComparing(InventoryDtos.LotResponse::id))
                .toList();
        int start = (int) Math.min(pageable.getOffset(), items.size());
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageResponse<>(items.subList(start, end), pageable.getPageNumber(),
                pageable.getPageSize(), items.size(),
                (int) Math.ceil((double) items.size() / Math.max(1, pageable.getPageSize())));
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.LotResponse quarantine(Long id) {
        InventoryLot lot = requireLot(id);
        if (!permissions.canOperateWarehouse(lot.getWarehouseId())) {
            throw new ForbiddenException("You do not have operating access to this warehouse");
        }
        lot.quarantine();
        auditService.record("INVENTORY_LOT_QUARANTINED", "INVENTORY_LOT", String.valueOf(id),
                "Inventory lot quarantined", Map.of("lotNumber", lot.getLotNumber()));
        return toResponse(lot);
    }

    @PreAuthorize("@permissions.has('inventory:adjust')")
    public InventoryDtos.LotResponse activate(Long id) {
        InventoryLot lot = requireLot(id);
        if (!permissions.canOperateWarehouse(lot.getWarehouseId())) {
            throw new ForbiddenException("You do not have operating access to this warehouse");
        }
        lot.activate();
        auditService.record("INVENTORY_LOT_ACTIVATED", "INVENTORY_LOT", String.valueOf(id),
                "Inventory lot activated", Map.of("lotNumber", lot.getLotNumber()));
        return toResponse(lot);
    }

    public Long resolveInboundLot(Long productId, Long warehouseId, Long lotId,
                                  String lotNumber, LocalDate expiryDate) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        Product.TrackingPolicy policy = product.getTrackingPolicy();
        if (policy == Product.TrackingPolicy.NONE) {
            if (lotId != null || normalize(lotNumber) != null || expiryDate != null) {
                throw new IllegalArgumentException("Lot details are not allowed for products without lot tracking");
            }
            return null;
        }
        if (lotId != null) {
            InventoryLot lot = requireLot(lotId);
            if (!lot.getProductId().equals(productId) || !lot.getWarehouseId().equals(warehouseId)) {
                throw new IllegalArgumentException("Lot does not belong to the specified product and warehouse");
            }
            if (lot.getStatus() != InventoryLot.Status.ACTIVE) {
                throw new ConflictException("Inactive or quarantined lot cannot receive stock");
            }
            if (expiryDate != null && lot.getExpiryDate() != null && !lot.getExpiryDate().equals(expiryDate)) {
                throw new ConflictException("Expiry date does not match the existing lot");
            }
            if (policy == Product.TrackingPolicy.EXPIRY && lot.getExpiryDate() == null) {
                throw new IllegalArgumentException("Expiry date is required for expiry-tracked products");
            }
            assertNotExpired(lot);
            return lot.getId();
        }
        String number = normalize(lotNumber);
        if (number == null) {
            throw new IllegalArgumentException("Lot number is required for " + policy + " tracked products");
        }
        if (policy == Product.TrackingPolicy.EXPIRY && expiryDate == null) {
            throw new IllegalArgumentException("Expiry date is required for expiry-tracked products");
        }
        if (expiryDate != null && !expiryDate.isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new ConflictException("Cannot receive an expired lot");
        }
        Optional<InventoryLot> existing = lots.findByProductIdAndWarehouseIdAndLotNumberIgnoreCase(
                productId, warehouseId, number);
        if (existing.isPresent()) {
            InventoryLot lot = existing.get();
            if (lot.getStatus() != InventoryLot.Status.ACTIVE) {
                throw new ConflictException("Inactive or quarantined lot cannot receive stock");
            }
            if (lot.getExpiryDate() != null && expiryDate != null
                    && !lot.getExpiryDate().equals(expiryDate)) {
                throw new ConflictException("Expiry date does not match the existing lot");
            }
            if (policy == Product.TrackingPolicy.EXPIRY && lot.getExpiryDate() == null) {
                throw new ConflictException("Existing lot is missing an expiry date");
            }
            assertNotExpired(lot);
            return lot.getId();
        }
        InventoryLot created = lots.saveAndFlush(new InventoryLot(productId, warehouseId, number, expiryDate));
        auditService.record("INVENTORY_LOT_CREATED", "INVENTORY_LOT", String.valueOf(created.getId()),
                "Inventory lot created during stock receipt", Map.of(
                        "productId", productId, "warehouseId", warehouseId, "lotNumber", created.getLotNumber()));
        return created.getId();
    }

    public InventoryDtos.LotResponse getLot(Long lotId) {
        return toResponse(requireLot(lotId));
    }

    public Long findLotId(Long productId, Long warehouseId, String lotNumber) {
        String number = normalize(lotNumber);
        if (number == null) return null;
        return lots.findByProductIdAndWarehouseIdAndLotNumberIgnoreCase(productId, warehouseId, number)
                .map(InventoryLot::getId)
                .orElseThrow(() -> new NotFoundException("Inventory lot not found: " + number));
    }

    public Long requireActiveLot(Long lotId, Long productId, Long warehouseId) {
        InventoryLot lot = requireLot(lotId);
        if (!lot.getProductId().equals(productId) || !lot.getWarehouseId().equals(warehouseId)) {
            throw new IllegalArgumentException("Lot does not belong to the specified product and warehouse");
        }
        if (lot.getStatus() != InventoryLot.Status.ACTIVE) {
            throw new ConflictException("Quarantined lot cannot be used for this stock operation");
        }
        assertNotExpired(lot);
        return lot.getId();
    }

    public List<StockLedgerService.BalanceKey> outboundBalanceKeys(Long productId, Long warehouseId,
                                                                   Long requestedLotId) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (product.getTrackingPolicy() == Product.TrackingPolicy.NONE) {
            if (requestedLotId != null) {
                throw new IllegalArgumentException("Lot details are not allowed for products without lot tracking");
            }
            return List.of(new StockLedgerService.BalanceKey(productId, warehouseId, null));
        }
        if (requestedLotId != null) {
            return List.of(new StockLedgerService.BalanceKey(productId, warehouseId,
                    requireActiveLot(requestedLotId, productId, warehouseId)));
        }
        return balances.findByProductIdAndWarehouseId(productId, warehouseId).stream()
                .map(StockBalance::getLotId)
                .filter(Objects::nonNull)
                .distinct()
                .map(lotId -> new StockLedgerService.BalanceKey(productId, warehouseId, lotId))
                .toList();
    }

    public List<LotAllocation> allocateOutbound(Long productId, Long warehouseId, Long requestedLotId,
                                                BigDecimal quantity,
                                                Map<StockLedgerService.BalanceKey, StockBalance> locked) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (product.getTrackingPolicy() == Product.TrackingPolicy.NONE) {
            StockBalance balance = locked.get(new StockLedgerService.BalanceKey(productId, warehouseId, null));
            if (balance == null || balance.getQuantityOnHand().compareTo(quantity) < 0) {
                BigDecimal available = balance == null ? BigDecimal.ZERO : balance.getQuantityOnHand();
                throw new InsufficientStockException("Insufficient stock for product " + productId
                        + " in warehouse " + warehouseId + ": available " + available.toPlainString()
                        + ", requested " + quantity.toPlainString());
            }
            return List.of(new LotAllocation(null, quantity));
        }
        Set<Long> candidateLotIds = locked.keySet().stream()
                .map(StockLedgerService.BalanceKey::lotId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, InventoryLot> lotMap = candidateLotIds.isEmpty() ? Map.of()
                : lots.findAllById(candidateLotIds).stream()
                        .collect(Collectors.toMap(InventoryLot::getId, Function.identity()));
        Comparator<StockBalance> fefo = Comparator.comparing(
                        (StockBalance b) -> lotMap.get(b.getLotId()) == null
                                ? null : lotMap.get(b.getLotId()).getExpiryDate(),
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(StockBalance::getLotId);
        List<StockBalance> candidates = locked.values().stream()
                .filter(b -> b.getLotId() != null)
                .sorted(fefo)
                .toList();
        BigDecimal totalAvailable = candidates.stream()
                .map(StockBalance::getQuantityOnHand)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalAvailable.compareTo(quantity) < 0) {
            throw new InsufficientStockException("Insufficient stock for product " + productId
                    + " in warehouse " + warehouseId
                    + (requestedLotId == null ? "" : " lot " + requestedLotId)
                    + ": available " + totalAvailable.toPlainString()
                    + ", requested " + quantity.toPlainString());
        }
        List<LotAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (StockBalance candidate : candidates) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) break;
            InventoryLot lot = lotMap.get(candidate.getLotId());
            if (lot == null) continue;
            if (lot.getStatus() != InventoryLot.Status.ACTIVE) continue;
            if (lot.getExpiryDate() != null && !lot.getExpiryDate().isAfter(LocalDate.now(ZoneOffset.UTC))) {
                continue;
            }
            BigDecimal take = remaining.min(candidate.getQuantityOnHand());
            if (take.compareTo(BigDecimal.ZERO) > 0) {
                allocations.add(new LotAllocation(lot.getId(), take));
                remaining = remaining.subtract(take);
            }
        }
        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            throw new InsufficientStockException("Insufficient non-expired active stock for product "
                    + productId + " in warehouse " + warehouseId
                    + ": requested " + quantity.toPlainString());
        }
        return allocations;
    }

    private void assertNotExpired(InventoryLot lot) {
        if (lot.getExpiryDate() != null && !lot.getExpiryDate().isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new ConflictException("Lot " + lot.getLotNumber() + " has expired");
        }
    }

    private InventoryLot requireLot(Long id) {
        return lots.findById(id).orElseThrow(() -> new NotFoundException("Inventory lot not found"));
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private InventoryDtos.LotResponse toResponse(InventoryLot lot) {
        return toResponse(lot, products.findById(lot.getProductId()).orElse(null));
    }

    private InventoryDtos.LotResponse toResponse(InventoryLot lot, Product product) {
        return new InventoryDtos.LotResponse(lot.getId(), lot.getProductId(),
                product == null ? null : product.getSku(), lot.getWarehouseId(),
                lot.getLotNumber(), lot.getExpiryDate(), lot.getStatus(), lot.getCreatedAt());
    }
}
