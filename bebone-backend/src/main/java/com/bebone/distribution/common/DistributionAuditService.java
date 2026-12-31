package com.bebone.distribution.common;

import com.bebone.audit.AuditService;
import com.bebone.security.BeboneUserDetails;
import com.bebone.users.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class DistributionAuditService {
    private final DistributionAuditEventRepository events;
    private final UserRepository users;
    private final AuditService auditService;

    public DistributionAuditService(DistributionAuditEventRepository events, UserRepository users,
                                    AuditService auditService) {
        this.events = events;
        this.users = users;
        this.auditService = auditService;
    }

    public void record(String entityType, Long entityId, String reference, String action, String details) {
        Long actorId = actorId();
        String username = username(actorId);
        events.saveAndFlush(new DistributionAuditEvent(entityType, entityId, reference, action, actorId, username, details));
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("entityReference", reference);
        meta.put("distributionAction", action);
        if (details != null) meta.put("details", details);
        auditService.record("DISTRIBUTION_" + action, entityType, reference == null ? String.valueOf(entityId) : reference,
                details == null ? action : details, meta);
    }

    public Long actorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        throw new IllegalStateException("Authentication required");
    }

    public String username(Long userId) {
        if (userId == null) return null;
        return users.findById(userId).map(u -> u.getUsername()).orElse(null);
    }
}
