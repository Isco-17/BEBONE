package com.bebone.distribution.common;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface DistributionAuditEventRepository extends JpaRepository<DistributionAuditEvent, Long> {
    List<DistributionAuditEvent> findByEntityTypeAndEntityIdOrderByActionAtAsc(String entityType, Long entityId);
}
