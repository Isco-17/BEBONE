package com.bebone.sales.order;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sales-orders")
@Tag(name = "Sales Orders", description = "Sales order capture, approval and fulfilment handoff")
public class SalesOrderController {
    private final SalesOrderService service;
    public SalesOrderController(SalesOrderService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create draft sales order (permission: sales:order)")
    public SalesOrderDtos.SalesOrderResponse create(@Valid @RequestBody SalesOrderDtos.CreateSalesOrderRequest request) {
        return service.create(request);
    }

    @GetMapping
    @Operation(summary = "List/search sales orders (permission: sales:read)")
    public PageResponse<SalesOrderDtos.SalesOrderResponse> list(@RequestParam(required = false) SalesOrder.Status status,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) Long warehouseId,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(status, customerId, warehouseId, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get sales order (permission: sales:read)")
    public SalesOrderDtos.SalesOrderResponse get(@PathVariable Long id) { return service.get(id); }

    @PutMapping("/{id}")
    @Operation(summary = "Update draft/returned sales order (permission: sales:order)")
    public SalesOrderDtos.SalesOrderResponse update(@PathVariable Long id,
            @Valid @RequestBody SalesOrderDtos.CreateSalesOrderRequest request) { return service.update(id, request); }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit sales order for approval (permission: sales:order)")
    public SalesOrderDtos.SalesOrderResponse submit(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.submit(id, request); }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve sales order (permission: sales:approve)")
    public SalesOrderDtos.SalesOrderResponse approve(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.approve(id, request); }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject sales order (permission: sales:approve)")
    public SalesOrderDtos.SalesOrderResponse reject(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.reject(id, request); }

    @PostMapping("/{id}/return")
    @Operation(summary = "Return sales order for correction (permission: sales:approve)")
    public SalesOrderDtos.SalesOrderResponse returnForCorrection(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.returnForCorrection(id, request); }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel sales order (permission: sales:order)")
    public SalesOrderDtos.SalesOrderResponse cancel(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.cancel(id, request); }

    @PostMapping("/{id}/fulfill")
    @Operation(summary = "Mark approved sales order fulfilled (permission: sales:fulfill)")
    public SalesOrderDtos.SalesOrderResponse fulfill(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.fulfill(id, request); }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close sales order (permission: sales:approve)")
    public SalesOrderDtos.SalesOrderResponse close(@PathVariable Long id,
            @RequestBody(required = false) SalesOrderDtos.DecisionRequest request) { return service.close(id, request); }
}
