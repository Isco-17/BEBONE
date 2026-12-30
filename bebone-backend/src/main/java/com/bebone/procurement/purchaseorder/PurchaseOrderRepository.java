package com.bebone.procurement.purchaseorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, JpaSpecificationExecutor<PurchaseOrder> {
    @Query("select p from PurchaseOrder p where p.status in ('ISSUED','PARTIALLY_RECEIVED') and p.expectedDeliveryDate is not null and p.expectedDeliveryDate < :today order by p.expectedDeliveryDate asc")
    List<PurchaseOrder> findOverdue(LocalDate today);
}
