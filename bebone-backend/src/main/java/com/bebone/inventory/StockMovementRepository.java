package com.bebone.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long>,
        JpaSpecificationExecutor<StockMovement> {
    Optional<StockMovement> findByReference(String reference);
    Optional<StockMovement> findByReversalOfId(Long reversalOfId);
    boolean existsByReversalOfId(Long reversalOfId);
}
