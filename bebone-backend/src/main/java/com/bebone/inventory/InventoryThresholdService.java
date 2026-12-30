package com.bebone.inventory;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.security.PermissionGuard;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

@Service
@Transactional
public class InventoryThresholdService {
    private final WarehouseStockThresholdRepository thresholds;
    private final StockBalanceRepository balances;
    private final WarehouseRepository warehouses;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final PermissionGuard permissions;
    private final AuditService auditService;

    public InventoryThresholdService(WarehouseStockThresholdRepository thresholds,
                                     StockBalanceRepository balances, WarehouseRepository warehouses,
                                     ProductRepository products, ProductService productService,
                                     UnitOfMeasureRepository units, PermissionGuard permissions,
                                     AuditService auditService) {
        this.thresholds = thresholds;
        this.balances = balances;
        this.warehouses = warehouses;
        this.products = products;
        this.productService = productService;
        this.units = units;
        this.permissions = permissions;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('inventory:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public InventoryDtos.BalanceResponse setThreshold(Long warehouseId, Long productId,
                                                      InventoryDtos.ThresholdRequest request) {
        BigDecimal threshold = QuantityRules.requireNonNegative(request.lowStockThreshold(), "lowStockThreshold");
        Warehouse warehouse = warehouses.findById(warehouseId)
                .orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!permissions.canAccessWarehouse(warehouseId)) {
            throw new ForbiddenException("Warehouse is outside your assigned scope");
        }
        productService.assertActiveForNewTransaction(productId);
        Product product = products.findById(productId).orElseThrow(() -> new NotFoundException("Product not found"));
        WarehouseStockThreshold record = thresholds.findByWarehouseIdAndProductId(warehouseId, productId)
                .orElseGet(() -> new WarehouseStockThreshold(warehouseId, productId, threshold));
        record.update(threshold);
        thresholds.save(record);
        auditService.record("LOW_STOCK_THRESHOLD_UPDATED", "WAREHOUSE_STOCK_THRESHOLD",
                warehouseId + ":" + productId, "Warehouse low-stock threshold configured",
                Map.of("warehouseCode", warehouse.getCode(), "productSku", product.getSku(),
                        "lowStockThreshold", threshold.toPlainString()));
        BigDecimal quantity = balances.findByWarehouseId(warehouseId).stream()
                .filter(b -> b.getProductId().equals(productId))
                .map(StockBalance::getQuantityOnHand)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new InventoryDtos.BalanceResponse(productId, product.getSku(), product.getName(),
                warehouseId, warehouse.getCode(), warehouse.getName(),
                units.findById(product.getBaseUomId()).map(u -> u.getCode()).orElse(null),
                quantity, threshold, null);
    }

    @PreAuthorize("@permissions.has('inventory:read') and @permissions.canAccessWarehouse(#warehouseId)")
    @Transactional(readOnly = true)
    public InventoryDtos.BalanceResponse getThreshold(Long warehouseId, Long productId) {
        Warehouse warehouse = warehouses.findById(warehouseId)
                .orElseThrow(() -> new NotFoundException("Warehouse not found"));
        Product product = products.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        BigDecimal threshold = thresholds.findByWarehouseIdAndProductId(warehouseId, productId)
                .map(WarehouseStockThreshold::getLowStockThreshold)
                .orElse(product.getLowStockThreshold());
        BigDecimal quantity = balances.findByWarehouseId(warehouseId).stream()
                .filter(b -> b.getProductId().equals(productId))
                .map(StockBalance::getQuantityOnHand)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new InventoryDtos.BalanceResponse(productId, product.getSku(), product.getName(),
                warehouseId, warehouse.getCode(), warehouse.getName(),
                units.findById(product.getBaseUomId()).map(u -> u.getCode()).orElse(null),
                quantity, threshold, null);
    }

    @PreAuthorize("@permissions.has('inventory:manage') and @permissions.canAccessWarehouse(#warehouseId)")
    public void deleteThreshold(Long warehouseId, Long productId) {
        WarehouseStockThreshold record = thresholds.findByWarehouseIdAndProductId(warehouseId, productId)
                .orElseThrow(() -> new NotFoundException("Warehouse low-stock threshold not found"));
        thresholds.delete(record);
        auditService.record("LOW_STOCK_THRESHOLD_DELETED", "WAREHOUSE_STOCK_THRESHOLD",
                warehouseId + ":" + productId, "Warehouse low-stock threshold removed",
                Map.of("warehouseId", warehouseId, "productId", productId));
    }
}
