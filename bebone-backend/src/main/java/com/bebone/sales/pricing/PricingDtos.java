package com.bebone.sales.pricing;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class PricingDtos {
    private PricingDtos() {}

    public record CreatePriceListRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 180) String name,
            @NotBlank @Size(max = 10) String currencyCode,
            LocalDate validFrom,
            LocalDate validTo,
            @Size(max = 1000) String notes) {}

    public record UpdatePriceListRequest(
            @NotBlank @Size(max = 180) String name,
            @NotBlank @Size(max = 10) String currencyCode,
            LocalDate validFrom,
            LocalDate validTo,
            @Size(max = 1000) String notes) {}

    public record StatusRequest(@NotNull PriceList.Status status) {}

    public record PriceItemRequest(
            @NotNull Long productId,
            @NotNull @DecimalMin(value = "0.0") @Digits(integer = 15, fraction = 4) BigDecimal unitPrice,
            LocalDate validFrom,
            LocalDate validTo,
            ProductPrice.Status status) {}

    public record ProductPriceResponse(Long id, Long priceListId, Long productId, String productSku, String productName,
                                       BigDecimal unitPrice, LocalDate validFrom, LocalDate validTo,
                                       ProductPrice.Status status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    public record PriceListResponse(Long id, String code, String name, String currencyCode, LocalDate validFrom,
                                    LocalDate validTo, PriceList.Status status, String notes,
                                    OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                    List<ProductPriceResponse> items) {}

    public record QuoteResponse(Long priceListId, String priceListCode, Long productId, String productSku,
                                BigDecimal unitPrice, String currencyCode, LocalDate asOf) {}
}
