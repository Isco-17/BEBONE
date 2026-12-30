package com.bebone.supplier;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;

public final class SupplierDtos {
    private SupplierDtos() {}

    public record CreateSupplierRequest(
            @NotBlank @Size(max = 40) String supplierCode,
            @NotBlank @Size(max = 180) String businessName,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 1000) String notes) {}

    public record UpdateSupplierRequest(
            @NotBlank @Size(max = 180) String businessName,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 1000) String notes) {}

    public record SupplierStatusRequest(@NotNull Supplier.Status status) {}

    public record SupplierResponse(Long id, String supplierCode, String businessName, String contactPerson,
                                   String phone, String email, String address, String notes,
                                   Supplier.Status status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        public static SupplierResponse from(Supplier s) {
            return new SupplierResponse(s.getId(), s.getSupplierCode(), s.getBusinessName(), s.getContactPerson(),
                    s.getPhone(), s.getEmail(), s.getAddress(), s.getNotes(), s.getStatus(),
                    s.getCreatedAt(), s.getUpdatedAt());
        }
    }
}
