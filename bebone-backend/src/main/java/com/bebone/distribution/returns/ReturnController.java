package com.bebone.distribution.returns;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/returns")
@Tag(name = "Distribution Returns", description = "Customer return cases, inspection and restock posting")
public class ReturnController {
    private final ReturnService service;
    public ReturnController(ReturnService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create return case (distribution:return)")
    public ReturnDtos.ReturnResponse create(@Valid @RequestBody ReturnDtos.CreateReturnRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List return cases (distribution:read)")
    public PageResponse<ReturnDtos.ReturnResponse> list(@RequestParam(required = false) ReturnCase.Status status,
            @RequestParam(required = false) Long warehouseId, @RequestParam(required = false) Long salesOrderId,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(status, warehouseId, salesOrderId, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get return case (distribution:read)")
    public ReturnDtos.ReturnResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/{id}/receive")
    @Operation(summary = "Record received returned goods (distribution:return)")
    public ReturnDtos.ReturnResponse receive(@PathVariable Long id, @Valid @RequestBody ReturnDtos.ReceiveRequest request) { return service.receive(id, request); }

    @PostMapping("/{id}/inspect")
    @Operation(summary = "Record inspection and disposition (distribution:return)")
    public ReturnDtos.ReturnResponse inspect(@PathVariable Long id, @Valid @RequestBody ReturnDtos.InspectRequest request) { return service.inspect(id, request); }

    @PostMapping("/{id}/post")
    @Operation(summary = "Post approved restock quantities to inventory (distribution:return_post)")
    public ReturnDtos.ReturnResponse post(@PathVariable Long id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.postToInventory(id, idempotencyKey);
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close return case (distribution:return)")
    public ReturnDtos.ReturnResponse close(@PathVariable Long id, @RequestBody(required = false) ReturnDtos.DecisionRequest request) { return service.close(id, request); }
}
