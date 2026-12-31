package com.bebone.distribution.fulfilment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class FulfilmentDtos {
    private FulfilmentDtos() {}

    public record LineRequest(
            @NotNull Long salesOrderLineId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal requestedQuantity
    ) {}

    public record CreateTaskRequest(
            @NotNull Long salesOrderId,
            @NotNull Long warehouseId,
            Long assignedToUserId,
            @Size(max = 1000) String notes,
            @NotEmpty List<@Valid LineRequest> lines
    ) {}

    public record AssignRequest(@NotNull Long assignedToUserId) {}
    public record DecisionRequest(@Size(max = 1000) String reason) {}

    public record PickLineRequest(
            @NotNull Long fulfilmentTaskLineId,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal pickedQuantity,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal shortageQuantity,
            @Size(max = 500) String notes
    ) {}

    public record PickRequest(@NotEmpty List<@Valid PickLineRequest> lines) {}

    public record PackLineRequest(
            @NotNull Long fulfilmentTaskLineId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal packedQuantity
    ) {}

    public record PackRequest(@NotEmpty List<@Valid PackLineRequest> lines) {}

    public record LineResponse(Long id, Long salesOrderLineId, Long productId, String productSku, String productName,
                               Long unitOfMeasureId, String uomCode,
                               BigDecimal requestedQuantity, BigDecimal pickedQuantity, BigDecimal packedQuantity,
                               BigDecimal dispatchedQuantity, BigDecimal shortageQuantity,
                               BigDecimal remainingToPick, BigDecimal remainingToPack, BigDecimal remainingToDispatch,
                               String notes) {}

    public record TaskResponse(Long id, String taskNumber, Long salesOrderId, String salesOrderNumber,
                               Long warehouseId, String warehouseCode, FulfilmentTask.Status status,
                               Long assignedTo, String assignedToUsername, String notes,
                               Long createdBy, String createdByUsername,
                               Long releasedBy, String releasedByUsername, OffsetDateTime releasedAt,
                               OffsetDateTime completedAt, Long cancelledBy, String cancelledByUsername,
                               OffsetDateTime cancelledAt, String cancelReason,
                               OffsetDateTime createdAt, OffsetDateTime updatedAt,
                               List<LineResponse> lines) {}
}
