package com.bebone.supplier;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/suppliers")
@Tag(name = "Suppliers", description = "Supplier master data and status management")
public class SupplierController {
    private final SupplierService service;
    public SupplierController(SupplierService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create supplier (permission: supplier:manage)")
    public SupplierDtos.SupplierResponse create(@Valid @RequestBody SupplierDtos.CreateSupplierRequest request) {
        return service.create(request);
    }

    @GetMapping
    @Operation(summary = "Search/list suppliers (permission: supplier:read)")
    public PageResponse<SupplierDtos.SupplierResponse> list(@RequestParam(required = false) String q,
            @RequestParam(required = false) Supplier.Status status,
            @PageableDefault(size = 20, sort = "supplierCode") Pageable pageable) {
        return service.list(q, status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get supplier (permission: supplier:read)")
    public SupplierDtos.SupplierResponse get(@PathVariable Long id) { return service.get(id); }

    @PutMapping("/{id}")
    @Operation(summary = "Update supplier (permission: supplier:manage)")
    public SupplierDtos.SupplierResponse update(@PathVariable Long id,
            @Valid @RequestBody SupplierDtos.UpdateSupplierRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate/deactivate supplier (permission: supplier:manage)")
    public SupplierDtos.SupplierResponse setStatus(@PathVariable Long id,
            @Valid @RequestBody SupplierDtos.SupplierStatusRequest request) {
        return service.setStatus(id, request.status());
    }
}
