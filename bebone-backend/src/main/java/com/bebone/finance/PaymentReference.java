package com.bebone.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "payment_references")
public class PaymentReference {
    public enum ReconciliationStatus { UNRECONCILED, RECONCILED, EXCLUDED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "invoice_id")
    private Long invoiceId;
    @Column(name = "external_reference", nullable = false, unique = true, length = 120)
    private String externalReference;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;
    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode;
    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;
    @Column(nullable = false, length = 80)
    private String source;
    @Enumerated(EnumType.STRING)
    @Column(name = "reconciliation_status", nullable = false, length = 30)
    private ReconciliationStatus reconciliationStatus;
    @Column(length = 1000)
    private String notes;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected PaymentReference() {}

    public PaymentReference(Long invoiceId, String externalReference, BigDecimal amount, String currencyCode,
                            LocalDate paymentDate, String source, String notes, Long createdBy) {
        this.invoiceId = invoiceId;
        this.externalReference = externalReference;
        this.amount = amount;
        this.currencyCode = currencyCode;
        this.paymentDate = paymentDate;
        this.source = source;
        this.notes = notes;
        this.createdBy = createdBy;
        this.reconciliationStatus = ReconciliationStatus.UNRECONCILED;
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void setReconciliationStatus(ReconciliationStatus status) {
        this.reconciliationStatus = status;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public Long getInvoiceId() { return invoiceId; }
    public String getExternalReference() { return externalReference; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrencyCode() { return currencyCode; }
    public LocalDate getPaymentDate() { return paymentDate; }
    public String getSource() { return source; }
    public ReconciliationStatus getReconciliationStatus() { return reconciliationStatus; }
    public String getNotes() { return notes; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
