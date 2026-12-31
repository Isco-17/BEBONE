package com.bebone.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "invoices")
public class Invoice {
    public enum Status { DRAFT, ISSUED, VOID }
    public enum ReconciliationStatus { UNRECONCILED, RECONCILED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "invoice_number", nullable = false, unique = true, length = 80)
    private String invoiceNumber;
    @Column(name = "sales_order_id", nullable = false)
    private Long salesOrderId;
    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;
    @Column(name = "due_date")
    private LocalDate dueDate;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;
    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode;
    @Column(name = "source_system", nullable = false, length = 80)
    private String sourceSystem;
    @Column(name = "external_reference", length = 120)
    private String externalReference;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;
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

    protected Invoice() {}

    public Invoice(String invoiceNumber, Long salesOrderId, LocalDate invoiceDate, LocalDate dueDate,
                   BigDecimal amount, String currencyCode, String sourceSystem, String externalReference,
                   String notes, Long createdBy) {
        this.invoiceNumber = invoiceNumber;
        this.salesOrderId = salesOrderId;
        this.invoiceDate = invoiceDate;
        this.dueDate = dueDate;
        this.amount = amount;
        this.currencyCode = currencyCode;
        this.sourceSystem = sourceSystem;
        this.externalReference = externalReference;
        this.notes = notes;
        this.createdBy = createdBy;
        this.status = Status.ISSUED;
        this.reconciliationStatus = ReconciliationStatus.UNRECONCILED;
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markReconciled() {
        this.reconciliationStatus = ReconciliationStatus.RECONCILED;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public void voidInvoice() {
        this.status = Status.VOID;
        this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public Long getSalesOrderId() { return salesOrderId; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrencyCode() { return currencyCode; }
    public String getSourceSystem() { return sourceSystem; }
    public String getExternalReference() { return externalReference; }
    public Status getStatus() { return status; }
    public ReconciliationStatus getReconciliationStatus() { return reconciliationStatus; }
    public String getNotes() { return notes; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
