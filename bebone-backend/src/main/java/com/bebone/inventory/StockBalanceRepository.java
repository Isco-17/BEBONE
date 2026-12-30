package com.bebone.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {
    List<StockBalance> findByWarehouseId(Long warehouseId);

    List<StockBalance> findByProductIdAndWarehouseId(Long productId, Long warehouseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from StockBalance b where b.productId = :productId and b.warehouseId = :warehouseId")
    Optional<StockBalance> findForUpdate(@Param("productId") Long productId,
                                         @Param("warehouseId") Long warehouseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from StockBalance b
            where b.productId = :productId and b.warehouseId = :warehouseId
            and b.lotId = :lotId
            """)
    Optional<StockBalance> findForUpdate(@Param("productId") Long productId,
                                         @Param("warehouseId") Long warehouseId,
                                         @Param("lotId") Long lotId);

    @Modifying
    @Query(value = """
            INSERT INTO stock_balances (product_id, warehouse_id, lot_id, quantity_on_hand, version, updated_at)
            VALUES (:productId, :warehouseId, NULL, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (product_id, warehouse_id) WHERE lot_id IS NULL DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    @Modifying
    @Query(value = """
            INSERT INTO stock_balances (product_id, warehouse_id, lot_id, quantity_on_hand, version, updated_at)
            VALUES (:productId, :warehouseId, :lotId, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (product_id, warehouse_id, lot_id) WHERE lot_id IS NOT NULL DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId,
                        @Param("lotId") Long lotId);
}
