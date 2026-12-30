package com.bebone.sales.pricing;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "price_lists")
public class PriceList {
    public enum Status { ACTIVE, INACTIVE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 40)
    private String code;
    @Column(nullable = false, length = 180)
    private String name;
    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode;
    @Column(name = "valid_from")
    private LocalDate validFrom;
    @Column(name = "valid_to")
    private LocalDate validTo;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.ACTIVE;
    @Column(length = 1000)
    private String notes;
    @Column(name = "created_by")
    private Long createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected PriceList() {}
    public PriceList(String code, String name, String currencyCode, LocalDate validFrom, LocalDate validTo,
                     String notes, Long createdBy) {
        this.code = code; this.name = name; this.currencyCode = currencyCode;
        this.validFrom = validFrom; this.validTo = validTo; this.notes = notes; this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void update(String name, String currencyCode, LocalDate validFrom, LocalDate validTo, String notes) {
        this.name = name; this.currencyCode = currencyCode; this.validFrom = validFrom; this.validTo = validTo; this.notes = notes;
    }
    public void setStatus(Status status) { this.status = status; }
    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCurrencyCode() { return currencyCode; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Status getStatus() { return status; }
    public String getNotes() { return notes; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
