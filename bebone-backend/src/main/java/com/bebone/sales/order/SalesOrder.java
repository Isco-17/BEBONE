package com.bebone.sales.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "sales_orders")
public class SalesOrder {
    public enum Status { DRAFT, SUBMITTED, RETURNED, APPROVED, REJECTED, CANCELLED, PARTIALLY_FULFILLED, FULFILLED, CLOSED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "order_number", nullable = false, unique = true, length = 80)
    private String orderNumber;
    @Column(name = "customer_id", nullable = false)
    private Long customerId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "price_list_id")
    private Long priceListId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.DRAFT;
    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;
    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal = BigDecimal.ZERO;
    @Column(name = "discount_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal discountTotal = BigDecimal.ZERO;
    @Column(name = "tax_rate_percent", nullable = false, precision = 7, scale = 4)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;
    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxAmount = BigDecimal.ZERO;
    @Column(name = "grand_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal grandTotal = BigDecimal.ZERO;
    @Column(length = 1000)
    private String notes;
    @Column(name = "source_reference", length = 120)
    private String sourceReference;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "approved_by")
    private Long approvedBy;
    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;
    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;
    @Column(name = "cancelled_by")
    private Long cancelledBy;
    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;
    @Column(name = "fulfilled_at")
    private OffsetDateTime fulfilledAt;
    @Column(name = "closed_by")
    private Long closedBy;
    @Column(name = "closed_at")
    private OffsetDateTime closedAt;
    @Column(name = "close_reason", length = 1000)
    private String closeReason;
    @Column(name = "amendment_count", nullable = false)
    private int amendmentCount;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<SalesOrderLine> lines = new ArrayList<>();

    protected SalesOrder() {}
    public SalesOrder(String orderNumber, Long customerId, Long warehouseId, Long priceListId,
                      LocalDate orderDate, String currencyCode, String notes, String sourceReference,
                      Long createdBy) {
        this.orderNumber = orderNumber; this.customerId = customerId; this.warehouseId = warehouseId;
        this.priceListId = priceListId; this.orderDate = orderDate; this.currencyCode = currencyCode;
        this.notes = notes; this.sourceReference = sourceReference; this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(SalesOrderLine line) { lines.add(line); line.setSalesOrder(this); }
    public void clearLines() { lines.clear(); }
    public void update(Long customerId, Long warehouseId, Long priceListId, LocalDate orderDate,
                       String currencyCode, String notes, String sourceReference) {
        this.customerId = customerId; this.warehouseId = warehouseId; this.priceListId = priceListId;
        this.orderDate = orderDate; this.currencyCode = currencyCode; this.notes = notes; this.sourceReference = sourceReference;
    }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent == null ? BigDecimal.ZERO : taxRatePercent; }
    public void recalculateTotals() {
        this.subtotal = lines.stream().map(SalesOrderLine::grossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        this.discountTotal = lines.stream().map(SalesOrderLine::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taxable = subtotal.subtract(discountTotal);
        if (taxable.compareTo(BigDecimal.ZERO) < 0) taxable = BigDecimal.ZERO;
        this.taxAmount = taxable.multiply(taxRatePercent).divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
        this.grandTotal = taxable.add(taxAmount);
    }
    public void submit() { this.status = Status.SUBMITTED; this.submittedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void approve(Long actorId) { this.status = Status.APPROVED; this.approvedBy = actorId; this.approvedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void reject() { this.status = Status.REJECTED; }
    public void returnForCorrection() { this.status = Status.RETURNED; }
    public void cancel(Long actorId, String reason) { this.status = Status.CANCELLED; this.cancelledBy = actorId; this.cancelledAt = OffsetDateTime.now(ZoneOffset.UTC); this.cancelReason = reason; }
    public void markFulfilled() { this.status = Status.FULFILLED; this.fulfilledAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void markPartiallyFulfilled() { this.status = Status.PARTIALLY_FULFILLED; }
    public void close(Long actorId, String reason) { this.status = Status.CLOSED; this.closedBy = actorId; this.closedAt = OffsetDateTime.now(ZoneOffset.UTC); this.closeReason = reason; }
    public void recordAmendment() { this.amendmentCount++; }

    public Long getId() { return id; }
    public String getOrderNumber() { return orderNumber; }
    public Long getCustomerId() { return customerId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getPriceListId() { return priceListId; }
    public Status getStatus() { return status; }
    public LocalDate getOrderDate() { return orderDate; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getDiscountTotal() { return discountTotal; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getGrandTotal() { return grandTotal; }
    public String getNotes() { return notes; }
    public String getSourceReference() { return sourceReference; }
    public Long getCreatedBy() { return createdBy; }
    public Long getApprovedBy() { return approvedBy; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public OffsetDateTime getSubmittedAt() { return submittedAt; }
    public Long getCancelledBy() { return cancelledBy; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public OffsetDateTime getFulfilledAt() { return fulfilledAt; }
    public Long getClosedBy() { return closedBy; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public String getCloseReason() { return closeReason; }
    public int getAmendmentCount() { return amendmentCount; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<SalesOrderLine> getLines() { return lines; }
}
