package com.bebone.distribution.consignment;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "consignments")
public class Consignment {
    public enum Status { DRAFT, READY_FOR_DISPATCH, DISPATCHED, IN_TRANSIT, PARTIALLY_DELIVERED, DELIVERED, FAILED, CANCELLED, CLOSED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "consignment_number", nullable = false, unique = true, length = 80)
    private String consignmentNumber;
    @Column(name = "sales_order_id", nullable = false)
    private Long salesOrderId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "fulfilment_task_id")
    private Long fulfilmentTaskId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.DRAFT;
    @Column(name = "carrier_name", length = 160)
    private String carrierName;
    @Column(name = "vehicle_reference", length = 120)
    private String vehicleReference;
    @Column(name = "driver_name", length = 160)
    private String driverName;
    @Column(name = "driver_contact", length = 80)
    private String driverContact;
    @Column(name = "destination_address", length = 500)
    private String destinationAddress;
    @Column(name = "dispatch_notes", length = 1000)
    private String dispatchNotes;
    @Column(name = "dispatch_reference", length = 120)
    private String dispatchReference;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "dispatched_by")
    private Long dispatchedBy;
    @Column(name = "dispatched_at")
    private OffsetDateTime dispatchedAt;
    @Column(name = "closed_by")
    private Long closedBy;
    @Column(name = "closed_at")
    private OffsetDateTime closedAt;
    @Column(name = "close_reason", length = 1000)
    private String closeReason;
    @Column(name = "cancelled_by")
    private Long cancelledBy;
    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
    @OneToMany(mappedBy = "consignment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ConsignmentLine> lines = new ArrayList<>();

    protected Consignment() {}

    public Consignment(String consignmentNumber, Long salesOrderId, Long warehouseId, Long fulfilmentTaskId,
                       String carrierName, String vehicleReference, String driverName, String driverContact,
                       String destinationAddress, String dispatchNotes, Long createdBy) {
        this.consignmentNumber = consignmentNumber;
        this.salesOrderId = salesOrderId;
        this.warehouseId = warehouseId;
        this.fulfilmentTaskId = fulfilmentTaskId;
        this.carrierName = carrierName;
        this.vehicleReference = vehicleReference;
        this.driverName = driverName;
        this.driverContact = driverContact;
        this.destinationAddress = destinationAddress;
        this.dispatchNotes = dispatchNotes;
        this.createdBy = createdBy;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC); }
    public void addLine(ConsignmentLine line) { lines.add(line); line.setConsignment(this); }
    public void markReady() { this.status = Status.READY_FOR_DISPATCH; }
    public void markDispatched(Long actorId, String dispatchReference) {
        this.status = Status.DISPATCHED;
        this.dispatchedBy = actorId;
        this.dispatchedAt = OffsetDateTime.now(ZoneOffset.UTC);
        this.dispatchReference = dispatchReference;
    }
    public void markInTransit() { if (this.status == Status.DISPATCHED) this.status = Status.IN_TRANSIT; }
    public void markPartiallyDelivered() { this.status = Status.PARTIALLY_DELIVERED; }
    public void markDelivered() { this.status = Status.DELIVERED; }
    public void markFailed() { this.status = Status.FAILED; }
    public void cancel(Long actorId, String reason) { this.status = Status.CANCELLED; this.cancelledBy = actorId; this.cancelledAt = OffsetDateTime.now(ZoneOffset.UTC); this.cancelReason = reason; }
    public void close(Long actorId, String reason) { this.status = Status.CLOSED; this.closedBy = actorId; this.closedAt = OffsetDateTime.now(ZoneOffset.UTC); this.closeReason = reason; }

    public Long getId() { return id; }
    public String getConsignmentNumber() { return consignmentNumber; }
    public Long getSalesOrderId() { return salesOrderId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getFulfilmentTaskId() { return fulfilmentTaskId; }
    public Status getStatus() { return status; }
    public String getCarrierName() { return carrierName; }
    public String getVehicleReference() { return vehicleReference; }
    public String getDriverName() { return driverName; }
    public String getDriverContact() { return driverContact; }
    public String getDestinationAddress() { return destinationAddress; }
    public String getDispatchNotes() { return dispatchNotes; }
    public String getDispatchReference() { return dispatchReference; }
    public Long getCreatedBy() { return createdBy; }
    public Long getDispatchedBy() { return dispatchedBy; }
    public OffsetDateTime getDispatchedAt() { return dispatchedAt; }
    public Long getClosedBy() { return closedBy; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public String getCloseReason() { return closeReason; }
    public Long getCancelledBy() { return cancelledBy; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<ConsignmentLine> getLines() { return lines; }
}
