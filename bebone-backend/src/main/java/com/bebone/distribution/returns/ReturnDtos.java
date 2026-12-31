package com.bebone.distribution.returns;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class ReturnDtos {
    private ReturnDtos() {}

    public record LineRequest(
            Long salesOrderLineId,
            Long consignmentLineId,
            @NotNull Long productId,
            @NotNull Long unitOfMeasureId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal requestedQuantity
    ) {}

    public record CreateReturnRequest(
            @NotNull Long salesOrderId,
            Long consignmentId,
            @NotNull Long warehouseId,
            @NotBlank @Size(max = 1000) String reason,
            @Size(max = 1000) String notes,
            @NotEmpty List<@Valid LineRequest> lines
    ) {}

    public record ReceiveLineRequest(
            @NotNull Long returnCaseLineId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal receivedQuantity
    ) {}

    public record ReceiveRequest(@NotEmpty List<@Valid ReceiveLineRequest> lines, @Size(max = 1000) String notes) {}

    public record InspectLineRequest(
            @NotNull Long returnCaseLineId,
            @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal inspectedQuantity,
            @NotNull ReturnCaseLine.Disposition disposition,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal approvedRestockQuantity,
            @Size(max = 1000) String conditionNotes
    ) {}

    public record InspectRequest(@NotEmpty List<@Valid InspectLineRequest> lines, @Size(max = 1000) String notes) {}

    public record DecisionRequest(@Size(max = 1000) String reason) {}

    public record LineResponse(Long id, Long salesOrderLineId, Long consignmentLineId, Long productId,
                               String productSku, String productName, Long unitOfMeasureId, String uomCode,
                               BigDecimal requestedQuantity, BigDecimal receivedQuantity, BigDecimal inspectedQuantity,
                               BigDecimal approvedRestockQuantity, BigDecimal postedRestockQuantity,
                               ReturnCaseLine.Disposition disposition, String conditionNotes, Long inventoryMovementId) {}

    public record ReturnResponse(Long id, String returnNumber, Long salesOrderId, String salesOrderNumber,
                                 Long consignmentId, String consignmentNumber, Long customerId, String customerName,
                                 Long warehouseId, String warehouseCode, ReturnCase.Status status,
                                 String reason, String notes,
                                 Long createdBy, String createdByUsername,
                                 Long receivedBy, String receivedByUsername, OffsetDateTime receivedAt,
                                 Long inspectedBy, String inspectedByUsername, OffsetDateTime inspectedAt,
                                 Long postedBy, String postedByUsername, OffsetDateTime postedAt,
                                 Long closedBy, String closedByUsername, OffsetDateTime closedAt, String closeReason,
                                 OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                 List<LineResponse> lines) {}
}
