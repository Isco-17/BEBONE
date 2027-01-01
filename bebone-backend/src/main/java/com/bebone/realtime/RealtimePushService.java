package com.bebone.realtime;

import com.bebone.security.PermissionGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class RealtimePushService {
    private static final Logger log = LoggerFactory.getLogger(RealtimePushService.class);
    private static final long TIMEOUT_MS = 5 * 60 * 1000L;

    private final ObjectMapper objectMapper;
    private final CopyOnWriteArrayList<Subscriber> subscribers = new CopyOnWriteArrayList<>();

    public RealtimePushService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public SseEmitter subscribe(PermissionGuard guard) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        Set<Long> warehouseIds = guard.hasGlobalScope() ? null : Set.copyOf(guard.accessibleWarehouseIds());
        Subscriber subscriber = new Subscriber(emitter, warehouseIds);
        subscribers.add(subscriber);
        emitter.onCompletion(() -> subscribers.remove(subscriber));
        emitter.onTimeout(() -> subscribers.remove(subscriber));
        emitter.onError(e -> subscribers.remove(subscriber));
        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of(
                    "status", "connected",
                    "at", OffsetDateTime.now().toString(),
                    "scope", warehouseIds == null ? "GLOBAL" : "WAREHOUSE_SCOPED")));
        } catch (IOException ex) {
            subscribers.remove(subscriber);
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    public void broadcast(DomainEvent event) {
        EventPayload payload = toPayload(event);
        List<Subscriber> dead = new ArrayList<>();
        for (Subscriber subscriber : subscribers) {
            if (!subscriber.canSee(event.getWarehouseId())) continue;
            try {
                subscriber.emitter.send(SseEmitter.event()
                        .id(String.valueOf(event.getId()))
                        .name("domain-event")
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                dead.add(subscriber);
            }
        }
        subscribers.removeAll(dead);
        if (!dead.isEmpty()) log.debug("Removed {} stale SSE subscribers", dead.size());
    }

    public EventPayload toPayload(DomainEvent event) {
        return new EventPayload(event.getId(), event.getEventType(), event.getEntityType(), event.getEntityId(),
                event.getWarehouseId(), event.getActorUsername(), event.getSummary(), event.getDetails(),
                event.getOccurredAt());
    }

    public record EventPayload(Long id, String eventType, String entityType, String entityId, Long warehouseId,
                               String actorUsername, String summary, Map<String, Object> details,
                               OffsetDateTime occurredAt) {}

    private record Subscriber(SseEmitter emitter, Set<Long> warehouseIds) {
        boolean canSee(Long eventWarehouseId) {
            if (warehouseIds == null) return true;
            if (eventWarehouseId == null) return true;
            return warehouseIds.contains(eventWarehouseId);
        }
    }
}
