package com.bebone.supplier;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class SupplierDtos {
    private SupplierDtos() {}

    public record CreateSupplierRequest(
            @NotBlank @Size(max = 40) String supplierCode,
            @NotBlank @Size(max = 180) String businessName,
            @Size(max = 80) String businessIdentifier,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 1000) String notes) {}

    public record UpdateSupplierRequest(
            @NotBlank @Size(max = 180) String businessName,
            @Size(max = 80) String businessIdentifier,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 1000) String notes) {}

    public record SupplierStatusRequest(@NotNull Supplier.Status status) {}

    public record LinkRequest(@NotNull Long productId,
                              @Size(max = 60) String supplierProductCode,
                              @Min(0) Integer leadTimeDays,
                              boolean preferredFlag,
                              @Size(max = 500) String notes) {}

    public record LinkResponse(Long id, Long supplierId, Long productId, String productSku, String productName,
                               String supplierProductCode, Integer leadTimeDays, boolean preferredFlag,
                               String notes, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    public record SupplierResponse(Long id, String supplierCode, String businessName, String businessIdentifier,
                                   String contactPerson, String phone, String email, String address, String notes,
                                   Supplier.Status status, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                   List<LinkResponse> productLinks) {
        public static SupplierResponse of(Supplier s, List<LinkResponse> links) {
            return new SupplierResponse(s.getId(), s.getSupplierCode(), s.getBusinessName(), s.getBusinessIdentifier(),
                    s.getContactPerson(), s.getPhone(), s.getEmail(), s.getAddress(), s.getNotes(), s.getStatus(),
                    s.getCreatedAt(), s.getUpdatedAt(), links);
        }
    }
}
