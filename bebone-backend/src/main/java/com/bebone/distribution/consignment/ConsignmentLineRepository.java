package com.bebone.distribution.consignment;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConsignmentLineRepository extends JpaRepository<ConsignmentLine, Long> {
    List<ConsignmentLine> findByConsignment_Id(Long consignmentId);
}
