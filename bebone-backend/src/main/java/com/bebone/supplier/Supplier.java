package com.bebone.supplier;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "suppliers")
public class Supplier {
    public enum Status { ACTIVE, INACTIVE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "supplier_code", nullable = false, unique = true, length = 40)
    private String supplierCode;
    @Column(name = "business_name", nullable = false, length = 180)
    private String businessName;
    @Column(name = "business_identifier", length = 80)
    private String businessIdentifier;
    @Column(name = "contact_person", length = 120)
    private String contactPerson;
    @Column(length = 40)
    private String phone;
    @Column(length = 160)
    private String email;
    @Column(length = 500)
    private String address;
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

    protected Supplier() {}

    public Supplier(String supplierCode, String businessName, String contactPerson, String phone,
                    String email, String address, String notes, Long createdBy) {
        this(supplierCode, businessName, null, contactPerson, phone, email, address, notes, createdBy);
    }

    public Supplier(String supplierCode, String businessName, String businessIdentifier, String contactPerson,
                    String phone, String email, String address, String notes, Long createdBy) {
        this.supplierCode = supplierCode;
        this.businessName = businessName;
        this.businessIdentifier = businessIdentifier;
        this.contactPerson = contactPerson;
        this.phone = phone;
        this.email = email;
        this.address = address;
        this.notes = notes;
        this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }

    public void update(String businessName, String businessIdentifier, String contactPerson, String phone,
                       String email, String address, String notes) {
        this.businessName = businessName;
        this.businessIdentifier = businessIdentifier;
        this.contactPerson = contactPerson;
        this.phone = phone;
        this.email = email;
        this.address = address;
        this.notes = notes;
    }

    public Long getId() { return id; }
    public String getSupplierCode() { return supplierCode; }
    public String getBusinessName() { return businessName; }
    public String getBusinessIdentifier() { return businessIdentifier; }
    public String getContactPerson() { return contactPerson; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getAddress() { return address; }
    public String getNotes() { return notes; }
    public Status getStatus() { return status; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setStatus(Status status) { this.status = status; }
}
