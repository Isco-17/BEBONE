package com.bebone.procurement.goodsreceipt;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class GoodsReceiptDtos {
    private GoodsReceiptDtos() {}

    public record LineRequest(@NotNull Long purchaseOrderLineId,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal deliveredQuantity,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal acceptedQuantity,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal rejectedQuantity,
                              @Size(max = 500) String rejectionReason) {}

    public record CreateGoodsReceiptRequest(@NotNull Long purchaseOrderId,
                                            @NotNull Long warehouseId,
                                            @Size(max = 120) String supplierDeliveryReference,
                                            @Size(max = 1000) String notes,
                                            @NotEmpty List<@Valid LineRequest> lines) {}

    public record DecisionRequest(@Size(max = 1000) String reason) {}

    public record LineResponse(Long id, Long purchaseOrderLineId, Long productId, String productSku, String productName,
                               BigDecimal deliveredQuantity, BigDecimal acceptedQuantity, BigDecimal rejectedQuantity,
                               String rejectionReason, Long inventoryMovementId, String inventoryMovementReference) {}

    public record GoodsReceiptResponse(Long id, String grnNumber, Long purchaseOrderId, String poNumber,
                                       Long warehouseId, String warehouseCode,
                                       String supplierDeliveryReference, Long receivedBy, String receivedByUsername,
                                       OffsetDateTime receivedAt, GoodsReceipt.Status status, String notes,
                                       OffsetDateTime submittedAt, Long postedBy, String postedByUsername, OffsetDateTime postedAt,
                                       String rejectionReason, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                       List<LineResponse> lines) {}
}
