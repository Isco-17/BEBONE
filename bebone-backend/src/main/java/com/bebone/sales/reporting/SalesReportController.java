package com.bebone.sales.reporting;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/sales")
@Tag(name = "Sales Reports", description = "Permission-scoped sales order and customer summaries")
public class SalesReportController {
    private final SalesReportService service;
    public SalesReportController(SalesReportService service) { this.service = service; }

    @GetMapping("/orders")
    @Operation(summary = "Sales order register/report (permission: sales:read)")
    public List<SalesReportDtos.OrderSummary> orders(@RequestParam(required = false) String status) {
        return service.orderRegister(status);
    }

    @GetMapping("/by-customer")
    @Operation(summary = "Sales summary by customer (permission: sales:read)")
    public List<SalesReportDtos.CustomerSummary> byCustomer(@RequestParam(required = false) Long customerId) {
        return service.byCustomer(customerId);
    }

    @GetMapping("/by-product")
    @Operation(summary = "Sales summary by product (permission: sales:read)")
    public List<SalesReportDtos.ProductSummary> byProduct(@RequestParam(required = false) Long productId) {
        return service.byProduct(productId);
    }
}
