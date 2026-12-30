package com.bebone.sales.customer;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "customers")
public class Customer {
    public enum Status { ACTIVE, INACTIVE }
    public enum Type { BUSINESS, INDIVIDUAL }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "customer_code", nullable = false, unique = true, length = 40)
    private String customerCode;
    @Column(nullable = false, length = 180)
    private String name;
    @Enumerated(EnumType.STRING)
    @Column(name = "customer_type", nullable = false, length = 30)
    private Type customerType = Type.BUSINESS;
    @Column(name = "contact_person", length = 120)
    private String contactPerson;
    @Column(length = 40)
    private String phone;
    @Column(length = 160)
    private String email;
    @Column(length = 500)
    private String address;
    @Column(name = "tax_identifier", length = 80)
    private String taxIdentifier;
    @Column(name = "credit_limit", precision = 19, scale = 4)
    private BigDecimal creditLimit;
    @Column(length = 1000)
    private String notes;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.ACTIVE;
    @Column(name = "created_by")
    private Long createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Customer() {}
    public Customer(String customerCode, String name, Type customerType, String contactPerson, String phone,
                    String email, String address, String taxIdentifier, BigDecimal creditLimit,
                    String notes, Long createdBy) {
        this.customerCode = customerCode; this.name = name;
        this.customerType = customerType == null ? Type.BUSINESS : customerType;
        this.contactPerson = contactPerson; this.phone = phone; this.email = email; this.address = address;
        this.taxIdentifier = taxIdentifier; this.creditLimit = creditLimit; this.notes = notes; this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void update(String name, Type customerType, String contactPerson, String phone, String email,
                       String address, String taxIdentifier, BigDecimal creditLimit, String notes) {
        this.name = name; this.customerType = customerType == null ? this.customerType : customerType;
        this.contactPerson = contactPerson; this.phone = phone; this.email = email; this.address = address;
        this.taxIdentifier = taxIdentifier; this.creditLimit = creditLimit; this.notes = notes;
    }
    public Long getId() { return id; }
    public String getCustomerCode() { return customerCode; }
    public String getName() { return name; }
    public Type getCustomerType() { return customerType; }
    public String getContactPerson() { return contactPerson; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getAddress() { return address; }
    public String getTaxIdentifier() { return taxIdentifier; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public String getNotes() { return notes; }
    public Status getStatus() { return status; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setStatus(Status status) { this.status = status; }
}
