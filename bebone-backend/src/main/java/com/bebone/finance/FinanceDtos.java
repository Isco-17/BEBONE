package com.bebone.finance;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public final class FinanceDtos {
    private FinanceDtos() {}

    public record CreateInvoiceRequest(
            @NotBlank @Size(max = 80) String invoiceNumber,
            @NotNull Long salesOrderId,
            @NotNull LocalDate invoiceDate,
            LocalDate dueDate,
            @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 4) BigDecimal amount,
            @NotBlank @Size(max = 10) String currencyCode,
            @NotBlank @Size(max = 80) String sourceSystem,
            @Size(max = 120) String externalReference,
            @Size(max = 1000) String notes
    ) {}

    public record CreatePaymentRequest(
            Long invoiceId,
            @NotBlank @Size(max = 120) String externalReference,
            @NotNull @DecimalMin("0.0001") @Digits(integer = 15, fraction = 4) BigDecimal amount,
            @NotBlank @Size(max = 10) String currencyCode,
            @NotNull LocalDate paymentDate,
            @NotBlank @Size(max = 80) String source,
            @Size(max = 1000) String notes
    ) {}

    public record ReconcilePaymentRequest(@Size(max = 1000) String notes) {}

    public record InvoiceResponse(
            Long id, String invoiceNumber, Long salesOrderId, String salesOrderNumber,
            LocalDate invoiceDate, LocalDate dueDate, BigDecimal amount, String currencyCode,
            String sourceSystem, String externalReference, Invoice.Status status,
            Invoice.ReconciliationStatus reconciliationStatus, String notes,
            String createdByUsername, OffsetDateTime createdAt
    ) {}

    public record PaymentResponse(
            Long id, Long invoiceId, String invoiceNumber, String externalReference,
            BigDecimal amount, String currencyCode, LocalDate paymentDate, String source,
            PaymentReference.ReconciliationStatus reconciliationStatus, String notes,
            String createdByUsername, OffsetDateTime createdAt
    ) {}

    public record FinanceBoundaryResponse(
            boolean statutory,
            boolean reconciliationEnabled,
            String label,
            String description,
            String currency,
            String timezone
    ) {}
}
