package com.bebone.procurement.purchaseorder;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class PurchaseOrderDtos {
    private PurchaseOrderDtos() {}

    public record LineRequest(@NotNull Long productId,
                              @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal orderedQuantity,
                              @NotNull @DecimalMin(value = "0.0") @Digits(integer = 15, fraction = 4) BigDecimal unitPrice,
                              @NotNull Long baseUomId,
                              @Size(max = 500) String notes) {}

    public record CreatePurchaseOrderRequest(@NotNull Long supplierId,
                                             Long requisitionId,
                                             LocalDate orderDate,
                                             @NotNull LocalDate expectedDeliveryDate,
                                             @NotBlank @Size(max = 10) String currencyCode,
                                             @Size(max = 1000) String notes,
                                             @Size(max = 120) String sourceReference,
                                             @Size(max = 120) String supplierInvoiceReference,
                                             @NotEmpty List<@Valid LineRequest> lines) {
        public CreatePurchaseOrderRequest(Long supplierId, Long requisitionId, LocalDate orderDate,
                                          LocalDate expectedDeliveryDate, String currencyCode, String notes,
                                          String sourceReference, List<LineRequest> lines) {
            this(supplierId, requisitionId, orderDate, expectedDeliveryDate, currencyCode, notes,
                    sourceReference, null, lines);
        }
    }

    public record AmendPurchaseOrderRequest(@NotBlank @Size(max = 1000) String reason,
                                            @NotNull LocalDate expectedDeliveryDate,
                                            @Size(max = 1000) String notes,
                                            @Size(max = 120) String supplierInvoiceReference,
                                            @NotEmpty List<@Valid LineRequest> lines) {}

    public record DecisionRequest(@Size(max = 1000) String comment, @Size(max = 1000) String reason) {
        public DecisionRequest(String comment) { this(comment, null); }
    }

    public record LineResponse(Long id, Long productId, String productSku, String productName,
                               BigDecimal orderedQuantity, BigDecimal receivedQuantity, BigDecimal outstandingQuantity,
                               BigDecimal unitPrice, Long baseUomId, String baseUomCode,
                               BigDecimal lineTotal, PurchaseOrderLine.LineStatus lineStatus, String notes) {}

    public record PurchaseOrderResponse(Long id, String poNumber, Long supplierId, String supplierCode, String supplierName,
                                        Long requisitionId, String requisitionNumber,
                                        LocalDate orderDate, LocalDate expectedDeliveryDate, String currencyCode,
                                        PurchaseOrder.Status status, BigDecimal subtotal, BigDecimal taxRatePercent,
                                        BigDecimal taxAmount, BigDecimal totalAmount, int amendmentCount,
                                        String notes, String sourceReference, String supplierInvoiceReference,
                                        Long createdBy, String createdByUsername,
                                        Long approvedBy, String approvedByUsername, OffsetDateTime approvedAt,
                                        Long issuedBy, String issuedByUsername, OffsetDateTime issuedAt,
                                        Long closedBy, String closedByUsername, OffsetDateTime closedAt, String closeReason,
                                        Long cancelledBy, String cancelledByUsername, OffsetDateTime cancelledAt, String cancelReason,
                                        OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                        List<LineResponse> lines) {}
}
