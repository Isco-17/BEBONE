package com.bebone.distribution.consignment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class ConsignmentDtos {
    private ConsignmentDtos() {}

    public record LineRequest(
            @NotNull Long salesOrderLineId,
            Long fulfilmentTaskLineId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
            @Size(max = 500) String notes
    ) {}

    public record CreateConsignmentRequest(
            @NotNull Long salesOrderId,
            @NotNull Long warehouseId,
            Long fulfilmentTaskId,
            @Size(max = 160) String carrierName,
            @Size(max = 120) String vehicleReference,
            @Size(max = 160) String driverName,
            @Size(max = 80) String driverContact,
            @Size(max = 500) String destinationAddress,
            @Size(max = 1000) String dispatchNotes,
            @NotEmpty List<@Valid LineRequest> lines
    ) {}

    public record DispatchRequest(
            @Size(max = 120) String dispatchReference,
            @Size(max = 1000) String notes
    ) {}

    public record DecisionRequest(@Size(max = 1000) String reason) {}

    public record LineResponse(Long id, Long fulfilmentTaskLineId, Long salesOrderLineId,
                               Long productId, String productSku, String productName,
                               Long unitOfMeasureId, String uomCode,
                               BigDecimal quantity, BigDecimal dispatchedQuantity, BigDecimal deliveredQuantity,
                               BigDecimal outstandingDeliveryQuantity, String notes) {}

    public record ConsignmentResponse(Long id, String consignmentNumber, Long salesOrderId, String salesOrderNumber,
                                      Long warehouseId, String warehouseCode, Long fulfilmentTaskId,
                                      Consignment.Status status,
                                      String carrierName, String vehicleReference, String driverName, String driverContact,
                                      String destinationAddress, String dispatchNotes, String dispatchReference,
                                      Long createdBy, String createdByUsername,
                                      Long dispatchedBy, String dispatchedByUsername, OffsetDateTime dispatchedAt,
                                      Long closedBy, String closedByUsername, OffsetDateTime closedAt, String closeReason,
                                      Long cancelledBy, String cancelledByUsername, OffsetDateTime cancelledAt, String cancelReason,
                                      OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                      List<LineResponse> lines) {}
}
