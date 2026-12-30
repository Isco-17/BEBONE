package com.bebone.inventory;

import com.bebone.common.PageResponse;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@Transactional
public class InventoryApprovalService {
    private final InventoryApprovalEventRepository events;
    private final StockTransferRepository transfers;
    private final StockCountRepository counts;
    private final UserRepository users;
    private final PermissionGuard permissions;

    public InventoryApprovalService(InventoryApprovalEventRepository events,
                                    StockTransferRepository transfers, StockCountRepository counts,
                                    UserRepository users, PermissionGuard permissions) {
        this.events = events;
        this.transfers = transfers;
        this.counts = counts;
        this.users = users;
        this.permissions = permissions;
    }

    public void record(String entityType, Long entityId, String reference,
                       String action, Long actorId, String comments) {
        events.saveAndFlush(new InventoryApprovalEvent(
                entityType, entityId, reference, action, actorId, comments));
    }

    @PreAuthorize("@permissions.has('inventory:read')")
    @Transactional(readOnly = true)
    public PageResponse<InventoryDtos.ApprovalEventResponse> list(String entityType, Long entityId,
                                                                  Pageable pageable) {
        List<Long> accessible = permissions.accessibleWarehouseIds();
        List<InventoryDtos.ApprovalEventResponse> items = events.findAll().stream()
                .filter(e -> entityType == null || e.getEntityType().equalsIgnoreCase(entityType))
                .filter(e -> entityId == null || e.getEntityId().equals(entityId))
                .filter(e -> isVisible(e, accessible))
                .sorted(Comparator.comparing(InventoryApprovalEvent::getCreatedAt).reversed()
                        .thenComparing(Comparator.comparing(InventoryApprovalEvent::getId).reversed()))
                .map(e -> new InventoryDtos.ApprovalEventResponse(e.getId(), e.getEntityType(),
                        e.getEntityId(), e.getEntityReference(), e.getAction(),
                        users.findById(e.getActorId()).map(u -> u.getUsername()).orElse(null),
                        e.getComments(), e.getCreatedAt()))
                .toList();
        int start = (int) Math.min(pageable.getOffset(), items.size());
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageResponse<>(items.subList(start, end), pageable.getPageNumber(),
                pageable.getPageSize(), items.size(),
                (int) Math.ceil((double) items.size() / Math.max(1, pageable.getPageSize())));
    }

    private boolean isVisible(InventoryApprovalEvent event, List<Long> accessible) {
        if (accessible.isEmpty()) return false;
        if ("STOCK_TRANSFER".equals(event.getEntityType())) {
            return transfers.findById(event.getEntityId())
                    .map(t -> accessible.contains(t.getSourceWarehouseId())
                            || accessible.contains(t.getDestinationWarehouseId()))
                    .orElse(false);
        }
        if ("STOCK_COUNT".equals(event.getEntityType())) {
            return counts.findById(event.getEntityId())
                    .map(c -> accessible.contains(c.getWarehouseId()))
                    .orElse(false);
        }
        return true;
    }
}
