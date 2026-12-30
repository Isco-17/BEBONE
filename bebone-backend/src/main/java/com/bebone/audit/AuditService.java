package com.bebone.audit;

import com.bebone.common.CorrelationIdFilter;
import com.bebone.security.BeboneUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

@Service
public class AuditService {
    private final AuditEventRepository auditEvents;

    public AuditService(AuditEventRepository auditEvents) { this.auditEvents = auditEvents; }

    @Transactional
    public void record(String action, String entityType, String entityId, String summary,
                       Map<String, Object> beforeAfter) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        BeboneUserDetails principal = (auth != null && auth.getPrincipal() instanceof BeboneUserDetails u)
                ? u : null;
        record(principal == null ? null : principal.userId(),
                principal == null ? "anonymous" : principal.username(),
                action, entityType, entityId, summary, beforeAfter);
    }

    @Transactional
    public void record(Long actorId, String actorUsername, String action, String entityType,
                       String entityId, String summary, Map<String, Object> beforeAfter) {
        var attrs = RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = (attrs instanceof ServletRequestAttributes sra) ? sra.getRequest() : null;
        String ip = request == null ? null : clientIp(request);
        String correlationId = request == null ? null : request.getHeader(CorrelationIdFilter.HEADER);
        auditEvents.save(new AuditEvent(actorId, actorUsername, action, entityType, entityId,
                summary, beforeAfter, ip, correlationId));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
