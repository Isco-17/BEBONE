package com.bebone.procurement.common;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/procurement/approval-events")
@Tag(name = "Procurement Approval History", description = "Status transitions, approvals, amendments and reversals")
public class ProcurementApprovalController {
    private final ProcurementApprovalQueryService service;
    public ProcurementApprovalController(ProcurementApprovalQueryService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List procurement approval and status events (permission: procurement:read)")
    public List<ProcurementApprovalQueryService.ApprovalEventResponse> list(
            @RequestParam(required = false) String documentType,
            @RequestParam(required = false) Long documentId) {
        return service.list(documentType, documentId);
    }
}
