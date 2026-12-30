package com.bebone.sales.customer;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers")
@Tag(name = "Customers", description = "Customer master data and status management")
public class CustomerController {
    private final CustomerService service;
    public CustomerController(CustomerService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create customer (permission: sales:customer_manage)")
    public CustomerDtos.CustomerResponse create(@Valid @RequestBody CustomerDtos.CreateCustomerRequest request) {
        return service.create(request);
    }

    @GetMapping
    @Operation(summary = "Search/list customers (permission: sales:read)")
    public PageResponse<CustomerDtos.CustomerResponse> list(@RequestParam(required = false) String q,
            @RequestParam(required = false) Customer.Status status,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return service.list(q, status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get customer (permission: sales:read)")
    public CustomerDtos.CustomerResponse get(@PathVariable Long id) { return service.get(id); }

    @PutMapping("/{id}")
    @Operation(summary = "Update customer (permission: sales:customer_manage)")
    public CustomerDtos.CustomerResponse update(@PathVariable Long id,
            @Valid @RequestBody CustomerDtos.UpdateCustomerRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate/deactivate customer (permission: sales:customer_manage)")
    public CustomerDtos.CustomerResponse setStatus(@PathVariable Long id,
            @Valid @RequestBody CustomerDtos.StatusRequest request) {
        return service.setStatus(id, request.status());
    }
}
