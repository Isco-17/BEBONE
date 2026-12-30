package com.bebone.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InventoryApprovalEventRepository extends JpaRepository<InventoryApprovalEvent, Long> {
    List<InventoryApprovalEvent> findByEntityTypeAndEntityIdOrderByCreatedAtDesc(String entityType, Long entityId);
}
