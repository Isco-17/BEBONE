package com.bebone.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WarehouseStockThresholdRepository extends JpaRepository<WarehouseStockThreshold, Long> {
    Optional<WarehouseStockThreshold> findByWarehouseIdAndProductId(Long warehouseId, Long productId);
    List<WarehouseStockThreshold> findByWarehouseId(Long warehouseId);
}
