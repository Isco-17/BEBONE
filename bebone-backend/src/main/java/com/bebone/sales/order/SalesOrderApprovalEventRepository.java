package com.bebone.sales.order;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SalesOrderApprovalEventRepository extends JpaRepository<SalesOrderApprovalEvent, Long> {
    List<SalesOrderApprovalEvent> findBySalesOrderIdOrderByActionAtAsc(Long salesOrderId);
}
