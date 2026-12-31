package com.bebone.audit;

import com.bebone.common.CorrelationIdFilter;
import com.bebone.security.BeboneUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

@Service
public class AuditService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper canonicalMapper;

    public AuditService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.canonicalMapper = objectMapper.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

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
        String prevHash = jdbc.queryForObject(
                "SELECT last_hash FROM audit_chain_head WHERE id = TRUE FOR UPDATE", String.class);
        if (prevHash == null) prevHash = "";
        AuditEvent event = new AuditEvent(actorId, actorUsername, action, entityType, entityId,
                summary, beforeAfter, ip, correlationId);
        String entryHash = computeHash(prevHash, event);
        event.assignChainHashes(prevHash, entryHash);
        jdbc.update("""
                        INSERT INTO audit_events
                            (actor_id, actor_username, action, entity_type, entity_id, occurred_at,
                             summary, before_after_summary, ip_address, correlation_id, prev_hash, entry_hash)
                        VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?)
                        """,
                actorId, actorUsername, action, entityType, entityId,
                java.sql.Timestamp.from(event.getOccurredAt().toInstant()),
                summary, beforeAfter == null ? null : canonicalJson(beforeAfter),
                ip, correlationId, prevHash, entryHash);
        jdbc.update("UPDATE audit_chain_head SET last_hash = ? WHERE id = TRUE", entryHash);
    }

    public String computeHash(String prevHash, AuditEvent e) {
        Instant instant = e.getOccurredAt().toInstant();
        long epochMicros = instant.getEpochSecond() * 1_000_000L + instant.getNano() / 1_000L;
        String canonical = String.join("\u001F",
                safe(prevHash),
                e.getActorId() == null ? "" : e.getActorId().toString(),
                safe(e.getActorUsername()),
                safe(e.getAction()),
                safe(e.getEntityType()),
                safe(e.getEntityId()),
                Long.toString(epochMicros),
                safe(e.getSummary()),
                canonicalJson(e.getBeforeAfterSummary()),
                safe(e.getIpAddress()),
                safe(e.getCorrelationId()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String canonicalJson(Map<String, Object> value) {
        try {
            return canonicalMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to canonicalise audit payload", ex);
        }
    }

    private String safe(String value) {
        return value == null ? "" : value.replace("\u001F", " ");
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
