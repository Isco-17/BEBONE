package com.bebone.locations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StorageLocationRepository extends JpaRepository<StorageLocation, Long> {
    boolean existsByWarehouseIdAndCodeIgnoreCase(Long warehouseId, String code);
    List<StorageLocation> findByWarehouseIdOrderByCode(Long warehouseId);
}
