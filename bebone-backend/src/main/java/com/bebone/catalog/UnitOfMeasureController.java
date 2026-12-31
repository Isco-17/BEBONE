package com.bebone.catalog;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/units-of-measure")
@Tag(name = "Units of Measure", description = "Unit of measure master data")
public class UnitOfMeasureController {
    private final UnitOfMeasureService service;

    public UnitOfMeasureController(UnitOfMeasureService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Search units of measure (permission: catalog:read)")
    public PageResponse<UnitOfMeasureDtos.UnitResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "code", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(q, active, pageable);
    }

    @GetMapping("/{id}")
    public UnitOfMeasureDtos.UnitResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UnitOfMeasureDtos.UnitResponse create(@Valid @RequestBody UnitOfMeasureDtos.CreateUnitRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public UnitOfMeasureDtos.UnitResponse update(@PathVariable Long id,
            @Valid @RequestBody UnitOfMeasureDtos.UpdateUnitRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public UnitOfMeasureDtos.UnitResponse deactivate(@PathVariable Long id) { return service.deactivate(id); }

    @PostMapping("/{id}/activate")
    public UnitOfMeasureDtos.UnitResponse activate(@PathVariable Long id) { return service.activate(id); }
}
