package com.bebone.distribution.fulfilment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface FulfilmentTaskRepository extends JpaRepository<FulfilmentTask, Long>, JpaSpecificationExecutor<FulfilmentTask> {
    boolean existsByTaskNumber(String taskNumber);

    @Query("""
            select coalesce(sum(l.requestedQuantity), 0)
            from FulfilmentTaskLine l
            join l.task t
            where t.salesOrderId = :salesOrderId
              and l.salesOrderLineId = :salesOrderLineId
              and t.status <> com.bebone.distribution.fulfilment.FulfilmentTask.Status.CANCELLED
            """)
    BigDecimal sumAllocatedForOrderLine(@Param("salesOrderId") Long salesOrderId,
                                        @Param("salesOrderLineId") Long salesOrderLineId);
}
