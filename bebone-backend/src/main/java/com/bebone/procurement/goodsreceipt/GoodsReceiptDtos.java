package com.bebone.procurement.goodsreceipt;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class GoodsReceiptDtos {
    private GoodsReceiptDtos() {}

    public record LineRequest(@NotNull Long purchaseOrderLineId,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal deliveredQuantity,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal acceptedQuantity,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal rejectedQuantity,
                              Long uomId,
                              @Size(max = 500) String rejectionReason,
                              Long lotId,
                              @Size(max = 80) String lotNumber,
                              LocalDate expiryDate) {
        public LineRequest(Long purchaseOrderLineId, BigDecimal deliveredQuantity,
                           BigDecimal acceptedQuantity, BigDecimal rejectedQuantity,
                           Long uomId, String rejectionReason) {
            this(purchaseOrderLineId, deliveredQuantity, acceptedQuantity, rejectedQuantity,
                    uomId, rejectionReason, null, null, null);
        }
    }

    public record CreateGoodsReceiptRequest(@NotNull Long purchaseOrderId,
                                            @NotNull Long warehouseId,
                                            @Size(max = 120) String supplierDeliveryReference,
                                            @Size(max = 120) String supplierInvoiceReference,
                                            @Size(max = 1000) String notes,
                                            Boolean overDeliveryOverride,
                                            @Size(max = 1000) String overrideReason,
                                            @NotEmpty List<@Valid LineRequest> lines) {
        public CreateGoodsReceiptRequest(Long purchaseOrderId, Long warehouseId, String supplierDeliveryReference,
                                         String notes, List<LineRequest> lines) {
            this(purchaseOrderId, warehouseId, supplierDeliveryReference, null, notes, false, null, lines);
        }
    }

    public record DecisionRequest(@Size(max = 1000) String reason) {}

    public record LineResponse(Long id, Long purchaseOrderLineId, Long productId, String productSku, String productName,
                               BigDecimal deliveredQuantity, BigDecimal acceptedQuantity, BigDecimal rejectedQuantity,
                               Long uomId, String uomCode, BigDecimal baseQuantity,
                               String rejectionReason, Long inventoryMovementId, String inventoryMovementReference,
                               Long reversalMovementId, String reversalMovementReference,
                               Long lotId, String lotNumber, LocalDate expiryDate) {
        public LineResponse(Long id, Long purchaseOrderLineId, Long productId, String productSku, String productName,
                            BigDecimal deliveredQuantity, BigDecimal acceptedQuantity, BigDecimal rejectedQuantity,
                            Long uomId, String uomCode, BigDecimal baseQuantity,
                            String rejectionReason, Long inventoryMovementId, String inventoryMovementReference,
                            Long reversalMovementId, String reversalMovementReference) {
            this(id, purchaseOrderLineId, productId, productSku, productName,
                    deliveredQuantity, acceptedQuantity, rejectedQuantity,
                    uomId, uomCode, baseQuantity, rejectionReason,
                    inventoryMovementId, inventoryMovementReference,
                    reversalMovementId, reversalMovementReference, null, null, null);
        }
    }

    public record GoodsReceiptResponse(Long id, String grnNumber, Long purchaseOrderId, String poNumber,
                                       Long warehouseId, String warehouseCode,
                                       String supplierDeliveryReference, String supplierInvoiceReference,
                                       Long receivedBy, String receivedByUsername, OffsetDateTime receivedAt,
                                       GoodsReceipt.Status status, String notes,
                                       OffsetDateTime submittedAt, Long postedBy, String postedByUsername, OffsetDateTime postedAt,
                                       boolean overDeliveryOverride, String overrideReason,
                                       String rejectionReason, String reversalReason,
                                       Long reversedBy, String reversedByUsername, OffsetDateTime reversedAt,
                                       Long reversalOfId, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                       List<LineResponse> lines) {}
}
