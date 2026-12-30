package com.bebone.inventory;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.security.PermissionGuard;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class InventoryQueryService {
    private final StockBalanceRepository balanceRepository;
    private final StockMovementRepository movementRepository;
    private final StockTransferRepository transferRepository;
    private final StockCountRepository countRepository;
    private final WarehouseStockThresholdRepository thresholdRepository;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final WarehouseRepository warehouses;
    private final PermissionGuard permissions;
    private final StockOperationService operationService;
    private final InventoryLotRepository lots;
    private final JdbcTemplate jdbc;

    public InventoryQueryService(StockBalanceRepository balanceRepository,
                                 StockMovementRepository movementRepository,
                                 StockTransferRepository transferRepository,
                                 StockCountRepository countRepository,
                                 WarehouseStockThresholdRepository thresholdRepository,
                                 ProductRepository products, UnitOfMeasureRepository units,
                                 WarehouseRepository warehouses,
                                 PermissionGuard permissions, StockOperationService operationService,
                                 InventoryLotRepository lots, JdbcTemplate jdbc) {
        this.balanceRepository = balanceRepository;
        this.movementRepository = movementRepository;
        this.transferRepository = transferRepository;
        this.countRepository = countRepository;
        this.thresholdRepository = thresholdRepository;
        this.products = products;
        this.units = units;
        this.warehouses = warehouses;
        this.permissions = permissions;
        this.operationService = operationService;
        this.lots = lots;
        this.jdbc = jdbc;
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public PageResponse<InventoryDtos.BalanceResponse> listBalances(Long productId, Long warehouseId,
                                                                     String q, Long lotId, Pageable pageable) {
        List<Long> accessible = accessibleWarehouseIds(warehouseId);
        Map<Long, Product> productMap = products.findAll().stream()
                .collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> uomCodes = units.findAll().stream()
                .collect(Collectors.toMap(u -> u.getId(), u -> u.getCode()));
        Map<Long, Warehouse> warehouseMap = warehouses.findAll().stream()
                .collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<Long, InventoryLot> lotMap = lots.findAll().stream()
                .collect(Collectors.toMap(InventoryLot::getId, l -> l));
        Map<String, BigDecimal> thresholds = thresholdRepository.findAll().stream()
                .collect(Collectors.toMap(t -> t.getWarehouseId() + ":" + t.getProductId(),
                        WarehouseStockThreshold::getLowStockThreshold));

        List<InventoryDtos.BalanceResponse> result = balanceRepository.findAll().stream()
                .filter(b -> accessible.contains(b.getWarehouseId()))
                .filter(b -> productId == null || b.getProductId().equals(productId))
                .filter(b -> warehouseId == null || b.getWarehouseId().equals(warehouseId))
                .filter(b -> lotId == null || Objects.equals(b.getLotId(), lotId))
                .filter(b -> matchesQuery(productMap.get(b.getProductId()), q))
                .map(b -> toBalanceResponse(b, productMap, uomCodes, warehouseMap, thresholds, lotMap))
                .sorted(Comparator.comparing(InventoryDtos.BalanceResponse::warehouseCode)
                        .thenComparing(InventoryDtos.BalanceResponse::productSku)
                        .thenComparing(InventoryDtos.BalanceResponse::lotNumber,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return page(result, pageable);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public InventoryDtos.StockOnHandReportResponse stockOnHandReport(Long productId, Long warehouseId,
                                                                      String q, Long lotId) {
        List<InventoryDtos.BalanceResponse> lines = listBalances(productId, warehouseId, q, lotId,
                org.springframework.data.domain.PageRequest.of(0, Integer.MAX_VALUE)).items();
        Map<String, BigDecimal> totals = new TreeMap<>();
        for (InventoryDtos.BalanceResponse line : lines) {
            String code = line.baseUomCode() == null ? "UNKNOWN" : line.baseUomCode();
            totals.merge(code, line.quantityOnHand(), BigDecimal::add);
        }
        List<InventoryDtos.UomTotal> uomTotals = totals.entrySet().stream()
                .map(e -> new InventoryDtos.UomTotal(e.getKey(), e.getValue())).toList();
        return new InventoryDtos.StockOnHandReportResponse(lines, uomTotals,
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public List<InventoryDtos.BalanceResponse> lowStockReport(Long warehouseId, Long productId) {
        List<Long> accessible = accessibleWarehouseIds(warehouseId);
        Map<Long, Product> productMap = products.findAll().stream()
                .collect(Collectors.toMap(Product::getId, p -> p));
        Map<Long, String> uomCodes = units.findAll().stream()
                .collect(Collectors.toMap(u -> u.getId(), u -> u.getCode()));
        Map<Long, Warehouse> warehouseMap = warehouses.findAll().stream()
                .collect(Collectors.toMap(Warehouse::getId, w -> w));
        Map<String, BigDecimal> overrides = thresholdRepository.findAll().stream()
                .collect(Collectors.toMap(t -> t.getWarehouseId() + ":" + t.getProductId(),
                        WarehouseStockThreshold::getLowStockThreshold));
        Map<String, BigDecimal> quantities = new HashMap<>();
        for (StockBalance balance : balanceRepository.findAll()) {
            if (!accessible.contains(balance.getWarehouseId())) continue;
            if (productId != null && !balance.getProductId().equals(productId)) continue;
            if (warehouseId != null && !balance.getWarehouseId().equals(warehouseId)) continue;
            String key = balance.getWarehouseId() + ":" + balance.getProductId();
            quantities.merge(key, balance.getQuantityOnHand(), BigDecimal::add);
        }
        Map<String, BigDecimal> thresholds = new HashMap<>();
        for (Long whId : accessible) {
            if (warehouseId != null && !whId.equals(warehouseId)) continue;
            for (Product product : productMap.values()) {
                if (productId != null && !product.getId().equals(productId)) continue;
                BigDecimal threshold = overrides.getOrDefault(whId + ":" + product.getId(),
                        product.getLowStockThreshold());
                if (threshold != null) thresholds.put(whId + ":" + product.getId(), threshold);
            }
        }
        Set<String> keys = new HashSet<>(quantities.keySet());
        keys.addAll(thresholds.keySet());
        List<InventoryDtos.BalanceResponse> result = new ArrayList<>();
        for (String key : keys) {
            BigDecimal threshold = thresholds.get(key);
            if (threshold == null) continue;
            BigDecimal quantity = quantities.getOrDefault(key, BigDecimal.ZERO);
            if (quantity.compareTo(threshold) > 0) continue;
            String[] parts = key.split(":");
            Long whId = Long.valueOf(parts[0]);
            Long prodId = Long.valueOf(parts[1]);
            Product product = productMap.get(prodId);
            Warehouse warehouse = warehouseMap.get(whId);
            result.add(new InventoryDtos.BalanceResponse(prodId,
                    product == null ? null : product.getSku(), product == null ? null : product.getName(),
                    whId, warehouse == null ? null : warehouse.getCode(),
                    warehouse == null ? null : warehouse.getName(),
                    product == null ? null : uomCodes.get(product.getBaseUomId()),
                    quantity, threshold, null, null, null, null));
        }
        return result.stream()
                .sorted(Comparator.comparing(InventoryDtos.BalanceResponse::quantityOnHand)
                        .thenComparing(InventoryDtos.BalanceResponse::productSku)
                        .thenComparing(InventoryDtos.BalanceResponse::warehouseCode))
                .toList();
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public PageResponse<InventoryDtos.MovementResponse> listMovements(Long productId, Long warehouseId,
            StockMovement.Type movementType, StockMovement.Status status, String reference,
            String sourceReference, Long lotId, Long storageLocationId,
            OffsetDateTime from, OffsetDateTime to, Pageable pageable) {
        List<Long> accessible = accessibleWarehouseIds(warehouseId);
        Specification<StockMovement> spec = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(root.get("warehouseId").in(accessible));
            if (productId != null) predicates.add(cb.equal(root.get("productId"), productId));
            if (warehouseId != null) predicates.add(cb.equal(root.get("warehouseId"), warehouseId));
            if (movementType != null) predicates.add(cb.equal(root.get("movementType"), movementType));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (lotId != null) predicates.add(cb.equal(root.get("lotId"), lotId));
            if (storageLocationId != null) predicates.add(cb.equal(root.get("storageLocationId"), storageLocationId));
            if (reference != null && !reference.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("reference")),
                        "%" + reference.toLowerCase() + "%"));
            }
            if (sourceReference != null && !sourceReference.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("sourceReference")),
                        "%" + sourceReference.toLowerCase() + "%"));
            }
            if (from != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<StockMovement> page = movementRepository.findAll(spec, pageable);
        return PageResponse.of(page.map(m -> operationService.toResponse(m, null, null)));
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public InventoryDtos.MovementResponse getMovement(Long id) {
        StockMovement movement = movementRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Stock movement not found"));
        requireWarehouseRead(movement.getWarehouseId());
        return operationService.toResponse(movement, null, null);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public PageResponse<InventoryDtos.TransferResponse> listTransfers(Long sourceWarehouseId,
                                                                     Long destinationWarehouseId,
                                                                     Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        List<InventoryDtos.TransferResponse> transfers = transferRepository.findAll().stream()
                .filter(t -> accessible.contains(t.getSourceWarehouseId())
                        || accessible.contains(t.getDestinationWarehouseId()))
                .filter(t -> sourceWarehouseId == null || t.getSourceWarehouseId().equals(sourceWarehouseId))
                .filter(t -> destinationWarehouseId == null || t.getDestinationWarehouseId().equals(destinationWarehouseId))
                .sorted(Comparator.comparing(StockTransfer::getPostedAt).reversed())
                .map(operationService::toResponse)
                .toList();
        return page(transfers, pageable);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public InventoryDtos.TransferResponse getTransfer(Long id) {
        StockTransfer transfer = transferRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Transfer not found"));
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (!accessible.contains(transfer.getSourceWarehouseId())
                && !accessible.contains(transfer.getDestinationWarehouseId())) {
            throw new ForbiddenException("Transfer is outside your warehouse scope");
        }
        return operationService.toResponse(transfer);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public PageResponse<InventoryDtos.CountResponse> listCounts(Long warehouseId, Pageable pageable) {
        List<Long> accessible = accessibleWarehouseIds(warehouseId);
        List<InventoryDtos.CountResponse> counts = countRepository.findAll().stream()
                .filter(c -> accessible.contains(c.getWarehouseId()))
                .filter(c -> warehouseId == null || c.getWarehouseId().equals(warehouseId))
                .sorted(Comparator.comparing(StockCount::getCountDate).reversed())
                .map(operationService::toResponse)
                .toList();
        return page(counts, pageable);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public InventoryDtos.CountResponse getCount(Long id) {
        StockCount count = countRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Stock count not found"));
        requireWarehouseRead(count.getWarehouseId());
        return operationService.toResponse(count);
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    public InventoryDtos.ReconciliationResponse reconcile() {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        Map<String, BigDecimal> ledgerTotals = new HashMap<>();
        if (!accessible.isEmpty()) {
            String placeholders = accessible.stream().map(x -> "?").collect(Collectors.joining(","));
            String sql = "SELECT product_id, warehouse_id, lot_id, SUM(quantity_delta) FROM stock_movements "
                    + "WHERE status = 'POSTED' AND warehouse_id IN (" + placeholders + ") "
                    + "GROUP BY product_id, warehouse_id, lot_id";
            jdbc.query(sql, accessible.toArray(), rs -> {
                BigDecimal quantity = rs.getBigDecimal(4);
                if (quantity == null) quantity = BigDecimal.ZERO;
                ledgerTotals.put(ledgerKey(rs.getLong(1), rs.getLong(2), rs.getObject(3, Long.class)), quantity);
            });
        }
        List<StockBalance> currentBalances = balanceRepository.findAll().stream()
                .filter(b -> accessible.contains(b.getWarehouseId())).toList();
        Set<String> keys = new HashSet<>(ledgerTotals.keySet());
        currentBalances.forEach(b -> keys.add(ledgerKey(b.getProductId(), b.getWarehouseId(), b.getLotId())));
        List<InventoryDtos.ReconciliationDiscrepancy> discrepancies = new ArrayList<>();
        for (String key : keys) {
            String[] parts = key.split(":");
            Long productId = Long.valueOf(parts[0]);
            Long warehouseId = Long.valueOf(parts[1]);
            Long lotId = "null".equals(parts[2]) ? null : Long.valueOf(parts[2]);
            BigDecimal ledgerQty = ledgerTotals.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal balanceQty = currentBalances.stream()
                    .filter(b -> b.getProductId().equals(productId) && b.getWarehouseId().equals(warehouseId)
                            && Objects.equals(b.getLotId(), lotId))
                    .map(StockBalance::getQuantityOnHand)
                    .findFirst().orElse(BigDecimal.ZERO);
            if (ledgerQty.compareTo(balanceQty) != 0) {
                discrepancies.add(new InventoryDtos.ReconciliationDiscrepancy(
                        productId, warehouseId, lotId, ledgerQty, balanceQty));
            }
        }
        return new InventoryDtos.ReconciliationResponse(currentBalances.size(), discrepancies.size(),
                discrepancies, OffsetDateTime.now(ZoneOffset.UTC));
    }

    private String ledgerKey(Long productId, Long warehouseId, Long lotId) {
        return productId + ":" + warehouseId + ":" + (lotId == null ? "null" : lotId);
    }

    private List<Long> accessibleWarehouseIds(Long requestedWarehouseId) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        if (requestedWarehouseId != null && !accessible.contains(requestedWarehouseId)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        return accessible;
    }

    private void requireWarehouseRead(Long warehouseId) {
        if (!permissions.canAccessWarehouse(warehouseId)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
    }

    private InventoryDtos.BalanceResponse toBalanceResponse(StockBalance balance,
            Map<Long, Product> productMap, Map<Long, String> uomCodes,
            Map<Long, Warehouse> warehouseMap, Map<String, BigDecimal> thresholds,
            Map<Long, InventoryLot> lotMap) {
        Product product = productMap.get(balance.getProductId());
        Warehouse warehouse = warehouseMap.get(balance.getWarehouseId());
        InventoryLot lot = balance.getLotId() == null ? null : lotMap.get(balance.getLotId());
        BigDecimal threshold = thresholds.get(balance.getWarehouseId() + ":" + balance.getProductId());
        if (threshold == null && product != null) threshold = product.getLowStockThreshold();
        return new InventoryDtos.BalanceResponse(
                balance.getProductId(), product == null ? null : product.getSku(),
                product == null ? null : product.getName(),
                balance.getWarehouseId(), warehouse == null ? null : warehouse.getCode(),
                warehouse == null ? null : warehouse.getName(),
                product == null ? null : uomCodes.get(product.getBaseUomId()),
                balance.getQuantityOnHand(), threshold, balance.getUpdatedAt(),
                balance.getLotId(), lot == null ? null : lot.getLotNumber(),
                lot == null ? null : lot.getExpiryDate());
    }

    private boolean matchesQuery(Product product, String q) {
        if (q == null || q.isBlank() || product == null) return q == null || q.isBlank();
        String needle = q.toLowerCase();
        return product.getSku().toLowerCase().contains(needle)
                || product.getName().toLowerCase().contains(needle);
    }

    private <T> PageResponse<T> page(List<T> items, Pageable pageable) {
        int start = (int) Math.min(pageable.getOffset(), items.size());
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageResponse<>(items.subList(start, end), pageable.getPageNumber(),
                pageable.getPageSize(), items.size(),
                (int) Math.ceil((double) items.size() / Math.max(1, pageable.getPageSize())));
    }
}
