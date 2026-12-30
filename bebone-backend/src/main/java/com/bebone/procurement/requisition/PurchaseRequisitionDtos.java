package com.bebone.procurement.requisition;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class PurchaseRequisitionDtos {
    private PurchaseRequisitionDtos() {}

    public record LineRequest(@NotNull Long productId,
                              @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
                              @NotNull Long baseUomId,
                              @Size(max = 500) String notes) {}

    public record CreateRequisitionRequest(@Size(max = 120) String department,
                                           LocalDate requiredBy,
                                           @Size(max = 1000) String justification,
                                           @NotEmpty List<@Valid LineRequest> lines) {}

    public record DecisionRequest(@Size(max = 1000) String comment) {}

    public record LineResponse(Long id, Long productId, String productSku, String productName,
                               BigDecimal quantity, Long baseUomId, String baseUomCode, String notes) {}

    public record RequisitionResponse(Long id, String requisitionNumber, Long requestedBy, String requestedByUsername,
                                      String department, LocalDate requiredBy, String justification,
                                      PurchaseRequisition.Status status, OffsetDateTime submittedAt,
                                      Long approvedBy, String approvedByUsername, OffsetDateTime approvedAt,
                                      String decisionComment, Long convertedPoId,
                                      OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                      List<LineResponse> lines) {}
}
