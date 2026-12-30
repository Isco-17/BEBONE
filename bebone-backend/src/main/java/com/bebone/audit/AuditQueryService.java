package com.bebone.audit;

import com.bebone.common.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
public class AuditQueryService {
    private final AuditEventRepository auditEvents;

    public AuditQueryService(AuditEventRepository auditEvents) { this.auditEvents = auditEvents; }

    @PreAuthorize("@permissions.has('audit:read')")
    @Transactional(readOnly = true)
    public PageResponse<AuditDtos.AuditEventResponse> search(Long actorId, String action, String entityType,
                                                             String entityId, OffsetDateTime from, OffsetDateTime to,
                                                             Pageable pageable) {
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100),
                Sort.by(Sort.Direction.DESC, "occurredAt"));
        org.springframework.data.jpa.domain.Specification<AuditEvent> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (actorId != null) predicates.add(cb.equal(root.get("actorId"), actorId));
            if (action != null && !action.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("action")), "%" + action.toLowerCase() + "%"));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("entityType")), entityType.toLowerCase()));
            }
            if (entityId != null && !entityId.isBlank()) predicates.add(cb.equal(root.get("entityId"), entityId));
            if (from != null) predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            if (to != null) predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), to));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return PageResponse.of(auditEvents.findAll(spec, sorted)
                .map(AuditDtos.AuditEventResponse::from));
    }
}
