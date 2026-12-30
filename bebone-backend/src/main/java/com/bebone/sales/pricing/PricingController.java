package com.bebone.sales.pricing;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Pricing", description = "Price lists, product prices and price quotes")
public class PricingController {
    private final PricingService service;
    public PricingController(PricingService service) { this.service = service; }

    @PostMapping("/price-lists")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create price list (permission: sales:price_manage)")
    public PricingDtos.PriceListResponse create(@Valid @RequestBody PricingDtos.CreatePriceListRequest request) {
        return service.createPriceList(request);
    }

    @GetMapping("/price-lists")
    @Operation(summary = "List price lists (permission: sales:read)")
    public PageResponse<PricingDtos.PriceListResponse> list(@RequestParam(required = false) String q,
            @RequestParam(required = false) PriceList.Status status,
            @PageableDefault(size = 20, sort = "code") Pageable pageable) {
        return service.listPriceLists(q, status, pageable);
    }

    @GetMapping("/price-lists/{id}")
    @Operation(summary = "Get price list (permission: sales:read)")
    public PricingDtos.PriceListResponse get(@PathVariable Long id) { return service.getPriceList(id); }

    @PutMapping("/price-lists/{id}")
    @Operation(summary = "Update price list (permission: sales:price_manage)")
    public PricingDtos.PriceListResponse update(@PathVariable Long id,
            @Valid @RequestBody PricingDtos.UpdatePriceListRequest request) {
        return service.updatePriceList(id, request);
    }

    @PatchMapping("/price-lists/{id}/status")
    @Operation(summary = "Activate/deactivate price list (permission: sales:price_manage)")
    public PricingDtos.PriceListResponse setStatus(@PathVariable Long id,
            @Valid @RequestBody PricingDtos.StatusRequest request) {
        return service.setStatus(id, request.status());
    }

    @PostMapping("/price-lists/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add product price to price list (permission: sales:price_manage)")
    public PricingDtos.ProductPriceResponse addItem(@PathVariable Long id,
            @Valid @RequestBody PricingDtos.PriceItemRequest request) {
        return service.addOrUpdatePrice(id, request);
    }

    @PutMapping("/price-lists/{id}/items/{priceId}")
    @Operation(summary = "Update product price (permission: sales:price_manage)")
    public PricingDtos.ProductPriceResponse updateItem(@PathVariable Long id, @PathVariable Long priceId,
            @Valid @RequestBody PricingDtos.PriceItemRequest request) {
        return service.updatePrice(id, priceId, request);
    }

    @GetMapping("/prices/quote")
    @Operation(summary = "Get applicable product price quote (permission: sales:read)")
    public PricingDtos.QuoteResponse quote(@RequestParam Long priceListId, @RequestParam Long productId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.quote(priceListId, productId, asOf);
    }
}
