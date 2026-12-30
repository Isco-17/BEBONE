package com.bebone.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface InventoryLotRepository extends JpaRepository<InventoryLot, Long> {
    Optional<InventoryLot> findByProductIdAndWarehouseIdAndLotNumberIgnoreCase(
            Long productId, Long warehouseId, String lotNumber);

    List<InventoryLot> findByProductIdAndWarehouseId(Long productId, Long warehouseId);

    List<InventoryLot> findByExpiryDateLessThanEqual(LocalDate date);
}
