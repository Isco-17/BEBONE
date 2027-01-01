package com.bebone.realtime;

import com.bebone.security.BeboneUserDetails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class DomainEventService {
    private static final Logger log = LoggerFactory.getLogger(DomainEventService.class);
    private final DomainEventRepository repository;
    private final RealtimePushService pushService;

    public DomainEventService(DomainEventRepository repository, RealtimePushService pushService) {
        this.repository = repository;
        this.pushService = pushService;
    }

    @Transactional
    public DomainEvent publish(String eventType, String entityType, String entityId, Long warehouseId,
                               String summary, Map<String, Object> details) {
        Long actorId = null;
        String actorUsername = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails user) {
            actorId = user.userId();
            actorUsername = user.username();
        }
        DomainEvent event = repository.save(new DomainEvent(eventType, entityType, entityId, warehouseId,
                actorId, actorUsername, summary, details));
        try {
            pushService.broadcast(event);
        } catch (Exception ex) {
            log.warn("Realtime push failed for event {}: {}", event.getId(), ex.getMessage());
        }
        return event;
    }
}
