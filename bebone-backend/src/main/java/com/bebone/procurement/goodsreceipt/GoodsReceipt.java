package com.bebone.procurement.goodsreceipt;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "goods_receipts")
public class GoodsReceipt {
    public enum Status { DRAFT, SUBMITTED, POSTED, REJECTED, REVERSED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "grn_number", nullable = false, unique = true, length = 80)
    private String grnNumber;
    @Column(name = "purchase_order_id", nullable = false)
    private Long purchaseOrderId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "supplier_delivery_reference", length = 120)
    private String supplierDeliveryReference;
    @Column(name = "supplier_invoice_reference", length = 120)
    private String supplierInvoiceReference;
    @Column(name = "received_by", nullable = false)
    private Long receivedBy;
    @Column(name = "received_at", nullable = false)
    private OffsetDateTime receivedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.DRAFT;
    @Column(length = 1000)
    private String notes;
    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;
    @Column(name = "posted_by")
    private Long postedBy;
    @Column(name = "posted_at")
    private OffsetDateTime postedAt;
    @Column(name = "over_delivery_override", nullable = false)
    private boolean overDeliveryOverride;
    @Column(name = "override_reason", length = 1000)
    private String overrideReason;
    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;
    @Column(name = "reversal_reason", length = 1000)
    private String reversalReason;
    @Column(name = "reversed_by")
    private Long reversedBy;
    @Column(name = "reversed_at")
    private OffsetDateTime reversedAt;
    @Column(name = "reversal_of_id")
    private Long reversalOfId;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "goodsReceipt", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<GoodsReceiptLine> lines = new ArrayList<>();

    protected GoodsReceipt() {}
    public GoodsReceipt(String grnNumber, Long purchaseOrderId, Long warehouseId, String supplierDeliveryReference,
                        Long receivedBy, String notes) {
        this(grnNumber, purchaseOrderId, warehouseId, supplierDeliveryReference, null, receivedBy, notes, false, null);
    }
    public GoodsReceipt(String grnNumber, Long purchaseOrderId, Long warehouseId, String supplierDeliveryReference,
                        String supplierInvoiceReference, Long receivedBy, String notes,
                        boolean overDeliveryOverride, String overrideReason) {
        this.grnNumber = grnNumber; this.purchaseOrderId = purchaseOrderId; this.warehouseId = warehouseId;
        this.supplierDeliveryReference = supplierDeliveryReference; this.supplierInvoiceReference = supplierInvoiceReference;
        this.receivedBy = receivedBy; this.notes = notes;
        this.overDeliveryOverride = overDeliveryOverride; this.overrideReason = overrideReason;
        var now = OffsetDateTime.now(ZoneOffset.UTC); this.receivedAt = now; this.createdAt = now; this.updatedAt = now;
    }
    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(GoodsReceiptLine line) { lines.add(line); line.setGoodsReceipt(this); }
    public void submit() { this.status = Status.SUBMITTED; this.submittedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void post(Long actorId) { this.status = Status.POSTED; this.postedBy = actorId; this.postedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void reject(String reason) { this.status = Status.REJECTED; this.rejectionReason = reason; }
    public void reverse(Long actorId, String reason) {
        this.status = Status.REVERSED; this.reversalReason = reason;
        this.reversedBy = actorId; this.reversedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getGrnNumber() { return grnNumber; }
    public Long getPurchaseOrderId() { return purchaseOrderId; }
    public Long getWarehouseId() { return warehouseId; }
    public String getSupplierDeliveryReference() { return supplierDeliveryReference; }
    public String getSupplierInvoiceReference() { return supplierInvoiceReference; }
    public Long getReceivedBy() { return receivedBy; }
    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public Status getStatus() { return status; }
    public String getNotes() { return notes; }
    public OffsetDateTime getSubmittedAt() { return submittedAt; }
    public Long getPostedBy() { return postedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public boolean isOverDeliveryOverride() { return overDeliveryOverride; }
    public String getOverrideReason() { return overrideReason; }
    public String getRejectionReason() { return rejectionReason; }
    public String getReversalReason() { return reversalReason; }
    public Long getReversedBy() { return reversedBy; }
    public OffsetDateTime getReversedAt() { return reversedAt; }
    public Long getReversalOfId() { return reversalOfId; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<GoodsReceiptLine> getLines() { return lines; }
}
