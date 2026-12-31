package com.bebone.distribution.consignment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface ConsignmentRepository extends JpaRepository<Consignment, Long>, JpaSpecificationExecutor<Consignment> {
    boolean existsByConsignmentNumber(String consignmentNumber);
    List<Consignment> findBySalesOrderId(Long salesOrderId);

    @Query("""
            select coalesce(sum(l.quantity), 0)
            from ConsignmentLine l
            join l.consignment c
            where c.salesOrderId = :salesOrderId
              and l.salesOrderLineId = :salesOrderLineId
              and c.status <> com.bebone.distribution.consignment.Consignment.Status.CANCELLED
            """)
    BigDecimal sumAllocatedForOrderLine(@Param("salesOrderId") Long salesOrderId,
                                        @Param("salesOrderLineId") Long salesOrderLineId);
}
