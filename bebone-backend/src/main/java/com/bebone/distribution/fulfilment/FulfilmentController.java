package com.bebone.distribution.fulfilment;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/fulfilment/tasks")
@Tag(name = "Distribution Fulfilment", description = "Fulfilment tasks, picking and packing")
public class FulfilmentController {
    private final FulfilmentService service;
    public FulfilmentController(FulfilmentService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create fulfilment task from approved sales order (distribution:manage)")
    public FulfilmentDtos.TaskResponse create(@Valid @RequestBody FulfilmentDtos.CreateTaskRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List fulfilment tasks (distribution:read)")
    public PageResponse<FulfilmentDtos.TaskResponse> list(@RequestParam(required = false) FulfilmentTask.Status status,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long salesOrderId,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(status, warehouseId, salesOrderId, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get fulfilment task (distribution:read)")
    public FulfilmentDtos.TaskResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/{id}/assign")
    @Operation(summary = "Assign fulfilment task (distribution:manage)")
    public FulfilmentDtos.TaskResponse assign(@PathVariable Long id, @Valid @RequestBody FulfilmentDtos.AssignRequest request) { return service.assign(id, request); }

    @PostMapping("/{id}/release")
    @Operation(summary = "Release fulfilment task for picking (distribution:manage)")
    public FulfilmentDtos.TaskResponse release(@PathVariable Long id) { return service.release(id); }

    @PostMapping("/{id}/pick")
    @Operation(summary = "Record picking results (distribution:manage)")
    public FulfilmentDtos.TaskResponse pick(@PathVariable Long id, @Valid @RequestBody FulfilmentDtos.PickRequest request) { return service.pick(id, request); }

    @PostMapping("/{id}/pack")
    @Operation(summary = "Record packing results (distribution:manage)")
    public FulfilmentDtos.TaskResponse pack(@PathVariable Long id, @Valid @RequestBody FulfilmentDtos.PackRequest request) { return service.pack(id, request); }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel fulfilment task (distribution:manage)")
    public FulfilmentDtos.TaskResponse cancel(@PathVariable Long id, @RequestBody(required = false) FulfilmentDtos.DecisionRequest request) { return service.cancel(id, request); }
}
