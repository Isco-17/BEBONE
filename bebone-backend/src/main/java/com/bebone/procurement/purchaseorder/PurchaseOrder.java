package com.bebone.procurement.purchaseorder;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder {
    public enum Status { DRAFT, PENDING_APPROVAL, APPROVED, ISSUED, PARTIALLY_RECEIVED, FULLY_RECEIVED, CLOSED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "po_number", nullable = false, unique = true, length = 80)
    private String poNumber;
    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;
    @Column(name = "requisition_id")
    private Long requisitionId;
    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;
    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;
    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.DRAFT;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal = BigDecimal.ZERO;
    @Column(name = "tax_rate_percent", nullable = false, precision = 7, scale = 4)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;
    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxAmount = BigDecimal.ZERO;
    @Column(name = "total_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalAmount = BigDecimal.ZERO;
    @Column(name = "amendment_count", nullable = false)
    private int amendmentCount;
    @Column(length = 1000)
    private String notes;
    @Column(name = "source_reference", length = 120)
    private String sourceReference;
    @Column(name = "supplier_invoice_reference", length = 120)
    private String supplierInvoiceReference;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "approved_by")
    private Long approvedBy;
    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;
    @Column(name = "issued_by")
    private Long issuedBy;
    @Column(name = "issued_at")
    private OffsetDateTime issuedAt;
    @Column(name = "cancelled_by")
    private Long cancelledBy;
    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;
    @Column(name = "closed_by")
    private Long closedBy;
    @Column(name = "closed_at")
    private OffsetDateTime closedAt;
    @Column(name = "close_reason", length = 1000)
    private String closeReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    protected PurchaseOrder() {}
    public PurchaseOrder(String poNumber, Long supplierId, Long requisitionId, LocalDate orderDate,
                         LocalDate expectedDeliveryDate, String currencyCode, String notes,
                         String sourceReference, Long createdBy) {
        this.poNumber = poNumber; this.supplierId = supplierId; this.requisitionId = requisitionId;
        this.orderDate = orderDate; this.expectedDeliveryDate = expectedDeliveryDate;
        this.currencyCode = currencyCode; this.notes = notes; this.sourceReference = sourceReference; this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(PurchaseOrderLine line) { lines.add(line); line.setPurchaseOrder(this); }
    public void clearLines() { lines.clear(); }
    public void update(Long supplierId, Long requisitionId, LocalDate orderDate, LocalDate expectedDeliveryDate,
                       String currencyCode, String notes, String sourceReference, String supplierInvoiceReference) {
        this.supplierId = supplierId; this.requisitionId = requisitionId; this.orderDate = orderDate;
        this.expectedDeliveryDate = expectedDeliveryDate; this.currencyCode = currencyCode; this.notes = notes;
        this.sourceReference = sourceReference; this.supplierInvoiceReference = supplierInvoiceReference;
    }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public void setSupplierInvoiceReference(String supplierInvoiceReference) { this.supplierInvoiceReference = supplierInvoiceReference; }
    public void recalculateTotals() {
        this.subtotal = lines.stream().map(PurchaseOrderLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal rate = taxRatePercent == null ? BigDecimal.ZERO : taxRatePercent;
        this.taxAmount = subtotal.multiply(rate)
                .divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
        this.totalAmount = subtotal.add(taxAmount);
    }
    public void submitForApproval() { this.status = Status.PENDING_APPROVAL; }
    public void approve(Long actorId) { this.status = Status.APPROVED; this.approvedBy = actorId; this.approvedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void returnForCorrection() { this.status = Status.DRAFT; }
    public void issue(Long actorId) { this.status = Status.ISSUED; this.issuedBy = actorId; this.issuedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markIssued() { this.status = Status.ISSUED; }
    public void markPartiallyReceived() { this.status = Status.PARTIALLY_RECEIVED; }
    public void markFullyReceived() { this.status = Status.FULLY_RECEIVED; }
    public void close(Long actorId, String reason) {
        this.status = Status.CLOSED; this.closedBy = actorId; this.closedAt = OffsetDateTime.now(ZoneOffset.UTC); this.closeReason = reason;
    }
    public void recordAmendment() { this.amendmentCount++; }
    public void cancel(Long actorId, String reason) { this.status = Status.CANCELLED; this.cancelledBy = actorId; this.cancelledAt = OffsetDateTime.now(ZoneOffset.UTC); this.cancelReason = reason; }

    public Long getId() { return id; }
    public String getPoNumber() { return poNumber; }
    public Long getSupplierId() { return supplierId; }
    public Long getRequisitionId() { return requisitionId; }
    public LocalDate getOrderDate() { return orderDate; }
    public LocalDate getExpectedDeliveryDate() { return expectedDeliveryDate; }
    public String getCurrencyCode() { return currencyCode; }
    public Status getStatus() { return status; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public int getAmendmentCount() { return amendmentCount; }
    public String getNotes() { return notes; }
    public String getSourceReference() { return sourceReference; }
    public String getSupplierInvoiceReference() { return supplierInvoiceReference; }
    public Long getCreatedBy() { return createdBy; }
    public Long getApprovedBy() { return approvedBy; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public Long getIssuedBy() { return issuedBy; }
    public OffsetDateTime getIssuedAt() { return issuedAt; }
    public Long getCancelledBy() { return cancelledBy; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public Long getClosedBy() { return closedBy; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public String getCloseReason() { return closeReason; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<PurchaseOrderLine> getLines() { return lines; }
}
