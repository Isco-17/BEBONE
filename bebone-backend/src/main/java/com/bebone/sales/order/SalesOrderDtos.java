package com.bebone.sales.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class SalesOrderDtos {
    private SalesOrderDtos() {}

    public record LineRequest(
            @NotNull Long productId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal orderedQuantity,
            @NotNull Long unitOfMeasureId,
            @DecimalMin(value = "0.0") @Digits(integer = 15, fraction = 4) BigDecimal unitPrice,
            @DecimalMin(value = "0.0") @Digits(integer = 15, fraction = 4) BigDecimal discountAmount,
            @Size(max = 500) String notes) {}

    public record CreateSalesOrderRequest(
            @NotNull Long customerId,
            @NotNull Long warehouseId,
            Long priceListId,
            LocalDate orderDate,
            @Size(max = 10) String currencyCode,
            @Size(max = 1000) String notes,
            @Size(max = 120) String sourceReference,
            @NotEmpty List<@Valid LineRequest> lines) {}

    public record DecisionRequest(@Size(max = 1000) String comment, @Size(max = 1000) String reason) {
        public DecisionRequest(String comment) { this(comment, null); }
    }

    public record LineResponse(Long id, Long productId, String productSku, String productName,
                               BigDecimal orderedQuantity, BigDecimal fulfilledQuantity, BigDecimal outstandingQuantity,
                               Long unitOfMeasureId, String uomCode, BigDecimal unitPrice,
                               BigDecimal discountAmount, BigDecimal taxAmount, BigDecimal lineTotal,
                               String notes) {}

    public record ApprovalEventResponse(Long id, String action, String actorUsername, String comment, OffsetDateTime actionAt) {}

    public record SalesOrderResponse(Long id, String orderNumber, Long customerId, String customerCode, String customerName,
                                     Long warehouseId, String warehouseCode, Long priceListId, String priceListCode,
                                     SalesOrder.Status status, LocalDate orderDate, String currencyCode,
                                     BigDecimal subtotal, BigDecimal discountTotal, BigDecimal taxRatePercent,
                                     BigDecimal taxAmount, BigDecimal grandTotal,
                                     String notes, String sourceReference,
                                     Long createdBy, String createdByUsername,
                                     Long approvedBy, String approvedByUsername, OffsetDateTime approvedAt,
                                     OffsetDateTime submittedAt, Long cancelledBy, String cancelledByUsername,
                                     OffsetDateTime cancelledAt, String cancelReason,
                                     OffsetDateTime fulfilledAt, Long closedBy, String closedByUsername,
                                     OffsetDateTime closedAt, String closeReason,
                                     int amendmentCount, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                     List<LineResponse> lines, List<ApprovalEventResponse> approvalHistory) {}
}
