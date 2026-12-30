package com.bebone.procurement.purchaseorder;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchase-orders")
@Tag(name = "Purchase Orders", description = "Purchase order lifecycle and approval")
public class PurchaseOrderController {
    private final PurchaseOrderService service;
    public PurchaseOrderController(PurchaseOrderService service) { this.service = service; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create draft PO (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse create(@Valid @RequestBody PurchaseOrderDtos.CreatePurchaseOrderRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List/search POs (permission: procurement:read)")
    public PageResponse<PurchaseOrderDtos.PurchaseOrderResponse> list(@RequestParam(required = false) PurchaseOrder.Status status,
            @RequestParam(required = false) Long supplierId, @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(status, supplierId, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get PO (permission: procurement:read)")
    public PurchaseOrderDtos.PurchaseOrderResponse get(@PathVariable Long id) { return service.get(id); }

    @PutMapping("/{id}")
    @Operation(summary = "Update draft PO (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse update(@PathVariable Long id, @Valid @RequestBody PurchaseOrderDtos.CreatePurchaseOrderRequest request) { return service.update(id, request); }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit PO for approval (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse submit(@PathVariable Long id, @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.submit(id, request); }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve PO (permission: procurement:approve)")
    public PurchaseOrderDtos.PurchaseOrderResponse approve(@PathVariable Long id, @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.approve(id, request); }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject/return PO for correction (permission: procurement:approve)")
    public PurchaseOrderDtos.PurchaseOrderResponse reject(@PathVariable Long id,
            @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.reject(id, request); }

    @PostMapping("/{id}/issue")
    @Operation(summary = "Issue approved PO (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse issue(@PathVariable Long id, @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.issue(id, request); }

    @PostMapping("/{id}/amend")
    @Operation(summary = "Controlled PO amendment with reason and reapproval where required (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse amend(@PathVariable Long id,
            @Valid @RequestBody PurchaseOrderDtos.AmendPurchaseOrderRequest request) { return service.amend(id, request); }

    @PostMapping("/{id}/close")
    @Operation(summary = "Administratively close PO (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse close(@PathVariable Long id,
            @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.close(id, request); }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel PO (permission: procurement:manage)")
    public PurchaseOrderDtos.PurchaseOrderResponse cancel(@PathVariable Long id, @RequestBody(required = false) PurchaseOrderDtos.DecisionRequest request) { return service.cancel(id, request); }
}
