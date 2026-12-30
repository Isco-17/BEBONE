package com.bebone.catalog;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products/{productId}/uom-conversions")
@Tag(name = "Product UOM Conversions", description = "Product-specific pack and unit conversion rules")
public class ProductUomConversionController {
    private final InventoryUomService service;

    public ProductUomConversionController(InventoryUomService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List product conversion rules (catalog:read)")
    public PageResponse<InventoryUomService.UomConversionResponse> list(
            @PathVariable Long productId, Pageable pageable) {
        return service.list(productId, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a product conversion rule (catalog:write)")
    public InventoryUomService.UomConversionResponse create(
            @PathVariable Long productId,
            @Valid @RequestBody InventoryUomService.UomConversionRequest request) {
        return service.create(productId, request);
    }

    @PostMapping("/{conversionId}/deactivate")
    @Operation(summary = "Deactivate a product conversion rule (catalog:write)")
    public void deactivate(@PathVariable Long productId, @PathVariable Long conversionId) {
        service.deactivate(productId, conversionId);
    }
}
