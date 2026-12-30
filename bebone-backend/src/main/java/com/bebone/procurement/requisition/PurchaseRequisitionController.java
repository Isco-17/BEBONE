package com.bebone.procurement.requisition;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchase-requisitions")
@Tag(name = "Purchase Requisitions", description = "Internal purchase demand capture and approval workflow")
public class PurchaseRequisitionController {
    private final PurchaseRequisitionService service;
    public PurchaseRequisitionController(PurchaseRequisitionService service) { this.service = service; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create draft requisition (permission: procurement:request)")
    public PurchaseRequisitionDtos.RequisitionResponse create(@Valid @RequestBody PurchaseRequisitionDtos.CreateRequisitionRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List/search requisitions (permission: procurement:read)")
    public PageResponse<PurchaseRequisitionDtos.RequisitionResponse> list(@RequestParam(required = false) PurchaseRequisition.Status status,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) { return service.list(status, pageable); }

    @GetMapping("/{id}")
    @Operation(summary = "Get requisition (permission: procurement:read)")
    public PurchaseRequisitionDtos.RequisitionResponse get(@PathVariable Long id) { return service.get(id); }

    @PutMapping("/{id}")
    @Operation(summary = "Update draft/returned requisition (permission: procurement:request)")
    public PurchaseRequisitionDtos.RequisitionResponse update(@PathVariable Long id,
            @Valid @RequestBody PurchaseRequisitionDtos.CreateRequisitionRequest request) { return service.update(id, request); }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit requisition (permission: procurement:request)")
    public PurchaseRequisitionDtos.RequisitionResponse submit(@PathVariable Long id) { return service.submit(id); }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve requisition (permission: procurement:approve)")
    public PurchaseRequisitionDtos.RequisitionResponse approve(@PathVariable Long id,
            @RequestBody(required = false) PurchaseRequisitionDtos.DecisionRequest request) { return service.approve(id, request); }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject requisition (permission: procurement:approve)")
    public PurchaseRequisitionDtos.RequisitionResponse reject(@PathVariable Long id,
            @RequestBody(required = false) PurchaseRequisitionDtos.DecisionRequest request) { return service.reject(id, request); }

    @PostMapping("/{id}/return")
    @Operation(summary = "Return requisition for correction (permission: procurement:approve)")
    public PurchaseRequisitionDtos.RequisitionResponse returnForCorrection(@PathVariable Long id,
            @RequestBody(required = false) PurchaseRequisitionDtos.DecisionRequest request) { return service.returnForCorrection(id, request); }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel draft/returned requisition (permission: procurement:request)")
    public PurchaseRequisitionDtos.RequisitionResponse cancel(@PathVariable Long id,
            @RequestBody(required = false) PurchaseRequisitionDtos.DecisionRequest request) { return service.cancel(id, request); }
}
