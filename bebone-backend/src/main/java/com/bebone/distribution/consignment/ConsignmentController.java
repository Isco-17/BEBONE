package com.bebone.distribution.consignment;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/consignments")
@Tag(name = "Distribution Consignments", description = "Consignment creation, dispatch and closure")
public class ConsignmentController {
    private final ConsignmentService service;
    public ConsignmentController(ConsignmentService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create consignment (distribution:manage)")
    public ConsignmentDtos.ConsignmentResponse create(@Valid @RequestBody ConsignmentDtos.CreateConsignmentRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List consignments (distribution:read)")
    public PageResponse<ConsignmentDtos.ConsignmentResponse> list(@RequestParam(required = false) Consignment.Status status,
            @RequestParam(required = false) Long warehouseId, @RequestParam(required = false) Long salesOrderId,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(status, warehouseId, salesOrderId, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get consignment (distribution:read)")
    public ConsignmentDtos.ConsignmentResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/{id}/ready")
    @Operation(summary = "Mark consignment ready for dispatch (distribution:manage)")
    public ConsignmentDtos.ConsignmentResponse ready(@PathVariable Long id) { return service.markReady(id); }

    @PostMapping("/{id}/dispatch")
    @Operation(summary = "Dispatch consignment and post stock issue (distribution:dispatch)")
    public ConsignmentDtos.ConsignmentResponse dispatch(@PathVariable Long id,
            @RequestBody(required = false) ConsignmentDtos.DispatchRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.dispatch(id, request, idempotencyKey);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel consignment (distribution:manage)")
    public ConsignmentDtos.ConsignmentResponse cancel(@PathVariable Long id, @RequestBody(required = false) ConsignmentDtos.DecisionRequest request) { return service.cancel(id, request); }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close consignment (distribution:manage)")
    public ConsignmentDtos.ConsignmentResponse close(@PathVariable Long id, @RequestBody(required = false) ConsignmentDtos.DecisionRequest request) { return service.close(id, request); }
}
