package com.bebone.audit;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1/audit-events")
@Tag(name = "Audit", description = "Read-only audit event search (AUD-001 to AUD-003)")
public class AuditController {
    private final AuditQueryService service;

    public AuditController(AuditQueryService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Search audit events (permission: audit:read; no mutation endpoints exist)")
    public PageResponse<AuditDtos.AuditEventResponse> search(
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.search(actorId, action, entityType, entityId, from, to, pageable);
    }

    @GetMapping("/verify-integrity")
    @Operation(summary = "Verify the append-only hash chain of audit events (permission: audit:read)")
    public AuditDtos.IntegrityReport verifyIntegrity() { return service.verifyIntegrity(); }
}
