package com.bebone.procurement.common;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProcurementApprovalEventRepository extends JpaRepository<ProcurementApprovalEvent, Long> {
    List<ProcurementApprovalEvent> findByDocumentTypeAndDocumentIdOrderByActionAtAsc(String documentType, Long documentId);
    List<ProcurementApprovalEvent> findByDocumentTypeOrderByActionAtAsc(String documentType);
}
