package com.bebone.procurement.goodsreceipt;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/goods-receipts")
@Tag(name = "Goods Receipts", description = "Goods received notes and inventory posting")
public class GoodsReceiptController {
    private final GoodsReceiptService service;
    public GoodsReceiptController(GoodsReceiptService service) { this.service = service; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create draft GRN (permission: procurement:receive)")
    public GoodsReceiptDtos.GoodsReceiptResponse create(@Valid @RequestBody GoodsReceiptDtos.CreateGoodsReceiptRequest request) { return service.create(request); }

    @GetMapping
    @Operation(summary = "List/search warehouse-scoped GRNs (permission: procurement:read)")
    public PageResponse<GoodsReceiptDtos.GoodsReceiptResponse> list(@RequestParam(required = false) Long purchaseOrderId,
            @RequestParam(required = false) GoodsReceipt.Status status,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.list(purchaseOrderId, status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get GRN (permission: procurement:read)")
    public GoodsReceiptDtos.GoodsReceiptResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit GRN (permission: procurement:receive)")
    public GoodsReceiptDtos.GoodsReceiptResponse submit(@PathVariable Long id, @RequestBody(required = false) GoodsReceiptDtos.DecisionRequest request) { return service.submit(id, request); }

    @PostMapping("/{id}/post")
    @Operation(summary = "Post GRN to inventory; accepts Idempotency-Key (permission: procurement:receive)")
    public GoodsReceiptDtos.GoodsReceiptResponse post(@PathVariable Long id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.post(id, idempotencyKey);
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject GRN before posting (permission: procurement:receive)")
    public GoodsReceiptDtos.GoodsReceiptResponse reject(@PathVariable Long id, @RequestBody(required = false) GoodsReceiptDtos.DecisionRequest request) { return service.reject(id, request); }

    @PostMapping("/{id}/reverse")
    @Operation(summary = "Reverse a posted GRN through compensating ledger entries (permission: procurement:override)")
    public GoodsReceiptDtos.GoodsReceiptResponse reverse(@PathVariable Long id,
            @RequestBody(required = false) GoodsReceiptDtos.DecisionRequest request) {
        return service.reverse(id, request);
    }
}
