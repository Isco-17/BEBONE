package com.bebone.distribution.delivery;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {
    List<DeliveryAttempt> findByConsignmentIdOrderByAttemptNumberAsc(Long consignmentId);

    @Query("select coalesce(max(a.attemptNumber), 0) from DeliveryAttempt a where a.consignmentId = :consignmentId")
    int maxAttemptNumber(@Param("consignmentId") Long consignmentId);
}
