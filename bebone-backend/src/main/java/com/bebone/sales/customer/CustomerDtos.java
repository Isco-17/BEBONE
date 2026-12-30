package com.bebone.sales.customer;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public final class CustomerDtos {
    private CustomerDtos() {}

    public record CreateCustomerRequest(
            @NotBlank @Size(max = 40) String customerCode,
            @NotBlank @Size(max = 180) String name,
            Customer.Type customerType,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 80) String taxIdentifier,
            @DecimalMin("0.0") @Digits(integer = 15, fraction = 4) BigDecimal creditLimit,
            @Size(max = 1000) String notes) {}

    public record UpdateCustomerRequest(
            @NotBlank @Size(max = 180) String name,
            Customer.Type customerType,
            @Size(max = 120) String contactPerson,
            @Size(max = 40) String phone,
            @Email @Size(max = 160) String email,
            @Size(max = 500) String address,
            @Size(max = 80) String taxIdentifier,
            @DecimalMin("0.0") @Digits(integer = 15, fraction = 4) BigDecimal creditLimit,
            @Size(max = 1000) String notes) {}

    public record StatusRequest(@NotNull Customer.Status status) {}

    public record CustomerResponse(Long id, String customerCode, String name, Customer.Type customerType,
                                   String contactPerson, String phone, String email, String address,
                                   String taxIdentifier, BigDecimal creditLimit, String notes,
                                   Customer.Status status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        public static CustomerResponse from(Customer c) {
            return new CustomerResponse(c.getId(), c.getCustomerCode(), c.getName(), c.getCustomerType(),
                    c.getContactPerson(), c.getPhone(), c.getEmail(), c.getAddress(), c.getTaxIdentifier(),
                    c.getCreditLimit(), c.getNotes(), c.getStatus(), c.getCreatedAt(), c.getUpdatedAt());
        }
    }
}
