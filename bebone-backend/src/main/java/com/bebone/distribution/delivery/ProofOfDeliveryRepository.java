package com.bebone.distribution.delivery;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProofOfDeliveryRepository extends JpaRepository<ProofOfDelivery, Long> {
    List<ProofOfDelivery> findByConsignmentIdOrderByCreatedAtAsc(Long consignmentId);
}
