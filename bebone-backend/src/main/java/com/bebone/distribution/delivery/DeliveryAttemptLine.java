package com.bebone.distribution.delivery;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "delivery_attempt_lines")
public class DeliveryAttemptLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_attempt_id", nullable = false)
    private DeliveryAttempt attempt;
    @Column(name = "consignment_line_id", nullable = false)
    private Long consignmentLineId;
    @Column(name = "delivered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal deliveredQuantity = BigDecimal.ZERO;
    @Column(name = "undelivered_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal undeliveredQuantity = BigDecimal.ZERO;
    @Column(length = 500)
    private String notes;

    protected DeliveryAttemptLine() {}

    public DeliveryAttemptLine(Long consignmentLineId, BigDecimal deliveredQuantity, BigDecimal undeliveredQuantity, String notes) {
        this.consignmentLineId = consignmentLineId;
        this.deliveredQuantity = deliveredQuantity == null ? BigDecimal.ZERO : deliveredQuantity;
        this.undeliveredQuantity = undeliveredQuantity == null ? BigDecimal.ZERO : undeliveredQuantity;
        this.notes = notes;
    }

    void setAttempt(DeliveryAttempt attempt) { this.attempt = attempt; }

    public Long getId() { return id; }
    public Long getConsignmentLineId() { return consignmentLineId; }
    public BigDecimal getDeliveredQuantity() { return deliveredQuantity; }
    public BigDecimal getUndeliveredQuantity() { return undeliveredQuantity; }
    public String getNotes() { return notes; }
}
