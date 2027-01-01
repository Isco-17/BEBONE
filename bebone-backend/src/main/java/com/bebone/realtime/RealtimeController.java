package com.bebone.realtime;

import com.bebone.security.PermissionGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/v1/realtime")
@Tag(name = "Realtime", description = "Live event stream and event polling for frontend synchronization")
public class RealtimeController {
    private final RealtimePushService pushService;
    private final DomainEventRepository events;
    private final PermissionGuard permissions;

    public RealtimeController(RealtimePushService pushService, DomainEventRepository events, PermissionGuard permissions) {
        this.pushService = pushService;
        this.events = events;
        this.permissions = permissions;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Subscribe to scoped domain events (SSE)")
    public SseEmitter stream() {
        return pushService.subscribe(permissions);
    }

    @GetMapping("/events")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Poll domain events after a known id (safe reconnect/catch-up)")
    public List<RealtimePushService.EventPayload> poll(@RequestParam(defaultValue = "0") long afterId,
                                                       @RequestParam(required = false) Long warehouseId,
                                                       @RequestParam(defaultValue = "100") int limit) {
        if (afterId < 0) throw new IllegalArgumentException("afterId must be >= 0");
        int safeLimit = Math.max(1, Math.min(limit, 500));
        Long scopeWarehouse = warehouseId;
        if (!permissions.hasGlobalScope()) {
            var allowed = permissions.accessibleWarehouseIds();
            if (scopeWarehouse != null && !allowed.contains(scopeWarehouse)) {
                throw new com.bebone.common.ForbiddenException("Warehouse is outside your assigned scope");
            }
            // scoped users: pass null and let repository return global+warehouse events, then filter precisely
        }
        Long repoWarehouseFilter = permissions.hasGlobalScope() ? scopeWarehouse : scopeWarehouse;
        List<DomainEvent> found = events.findAfter(afterId, repoWarehouseFilter, PageRequest.of(0, safeLimit));
        var allowed = permissions.hasGlobalScope() ? null : new java.util.HashSet<>(permissions.accessibleWarehouseIds());
        return found.stream()
                .filter(e -> allowed == null || e.getWarehouseId() == null || allowed.contains(e.getWarehouseId()))
                .limit(safeLimit)
                .map(pushService::toPayload)
                .toList();
    }
}
