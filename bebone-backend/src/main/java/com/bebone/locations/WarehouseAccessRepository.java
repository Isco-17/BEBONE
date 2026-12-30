package com.bebone.locations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WarehouseAccessRepository extends JpaRepository<WarehouseAccess, Long> {
    List<WarehouseAccess> findByWarehouseIdOrderByUserId(Long warehouseId);
    List<WarehouseAccess> findByUserIdAndActiveTrue(Long userId);
    Optional<WarehouseAccess> findByUserIdAndWarehouseId(Long userId, Long warehouseId);
    boolean existsByUserId(Long userId);
}
