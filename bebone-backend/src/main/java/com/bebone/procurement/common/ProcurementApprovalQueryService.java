package com.bebone.procurement.common;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ProcurementApprovalQueryService {
    private final ProcurementApprovalEventRepository events;

    public ProcurementApprovalQueryService(ProcurementApprovalEventRepository events) {
        this.events = events;
    }

    public record ApprovalEventResponse(Long id, String documentType, Long documentId, String documentReference,
                                        String action, String stage, Long actorId, String actorUsername,
                                        String comment, OffsetDateTime actionAt) {
        public static ApprovalEventResponse from(ProcurementApprovalEvent e) {
            return new ApprovalEventResponse(e.getId(), e.getDocumentType(), e.getDocumentId(), e.getDocumentReference(),
                    e.getAction(), e.getStage(), e.getActorId(), e.getActorUsername(), e.getComment(), e.getActionAt());
        }
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    public List<ApprovalEventResponse> list(String documentType, Long documentId) {
        if (documentId != null) {
            return events.findByDocumentTypeAndDocumentIdOrderByActionAtAsc(documentType, documentId).stream()
                    .map(ApprovalEventResponse::from).toList();
        }
        if (documentType != null) {
            return events.findByDocumentTypeOrderByActionAtAsc(documentType).stream()
                    .map(ApprovalEventResponse::from).toList();
        }
        return events.findAll().stream()
                .sorted(java.util.Comparator.comparing(ProcurementApprovalEvent::getActionAt))
                .map(ApprovalEventResponse::from).toList();
    }
}
