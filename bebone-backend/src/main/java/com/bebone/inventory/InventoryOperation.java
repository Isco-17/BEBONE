package com.bebone.inventory;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "inventory_operations")
public class InventoryOperation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;
    @Column(name = "operation_type", nullable = false, length = 40)
    private String operationType;
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
    @Column(name = "result_reference", nullable = false, length = 80)
    private String resultReference;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected InventoryOperation() {}

    public InventoryOperation(String idempotencyKey, String operationType, String requestHash,
                              String resultReference, Long createdBy) {
        this.idempotencyKey = idempotencyKey;
        this.operationType = operationType;
        this.requestHash = requestHash;
        this.resultReference = resultReference;
        this.createdBy = createdBy;
        this.createdAt = OffsetDateTime.now(java.time.ZoneOffset.UTC);
    }

    public String getResultReference() { return resultReference; }
    public String getRequestHash() { return requestHash; }
    public String getOperationType() { return operationType; }
}
