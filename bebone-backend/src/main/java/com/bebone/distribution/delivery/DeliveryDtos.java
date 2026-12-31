package com.bebone.distribution.delivery;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class DeliveryDtos {
    private DeliveryDtos() {}

    public record AttemptLineRequest(
            @NotNull Long consignmentLineId,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal deliveredQuantity,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 14, fraction = 4) BigDecimal undeliveredQuantity,
            @Size(max = 500) String notes
    ) {}

    public record PodRequest(
            @NotBlank @Size(max = 60) String evidenceType,
            @NotBlank @Size(max = 500) String evidenceReference,
            @Size(max = 160) String recipientName,
            @Size(max = 120) String recipientContact,
            OffsetDateTime capturedAt,
            @Size(max = 1000) String notes
    ) {}

    public record CreateAttemptRequest(
            @NotNull DeliveryAttempt.Status status,
            OffsetDateTime attemptedAt,
            @Size(max = 1000) String outcomeNotes,
            @Size(max = 500) String failureReason,
            @Size(max = 160) String recipientName,
            @Size(max = 160) String recipientReference,
            @NotEmpty List<@Valid AttemptLineRequest> lines,
            @Valid PodRequest proofOfDelivery
    ) {}

    public record AttemptLineResponse(Long id, Long consignmentLineId, Long productId, String productSku,
                                      BigDecimal deliveredQuantity, BigDecimal undeliveredQuantity, String notes) {}

    public record PodResponse(Long id, Long consignmentId, Long deliveryAttemptId, String evidenceType,
                              String evidenceReference, String recipientName, String recipientContact,
                              OffsetDateTime capturedAt, String notes, String recordedByUsername, OffsetDateTime createdAt) {}

    public record AttemptResponse(Long id, Long consignmentId, Integer attemptNumber, DeliveryAttempt.Status status,
                                  OffsetDateTime attemptedAt, String outcomeNotes, String failureReason,
                                  String recipientName, String recipientReference, String recordedByUsername,
                                  OffsetDateTime createdAt, List<AttemptLineResponse> lines, PodResponse proofOfDelivery) {}
}
