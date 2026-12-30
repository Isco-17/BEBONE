package com.bebone.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class InventoryDtos {
    private InventoryDtos() {}

    public record StockMovementRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @NotBlank @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason,
        Long storageLocationId,
        Long uomId,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate
    ) {
        public StockMovementRequest(Long productId, Long warehouseId, BigDecimal quantity,
                                    String sourceReference, String reason, Long storageLocationId) {
            this(productId, warehouseId, quantity, sourceReference, reason, storageLocationId,
                    null, null, null, null);
        }
    }

    public record OpeningBalanceRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @NotBlank @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason,
        Long storageLocationId,
        Long uomId,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate
    ) {}

    public record AdjustmentRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @Digits(integer = 14, fraction = 4) BigDecimal quantityDelta,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate,
        Long uomId
    ) {
        public AdjustmentRequest(Long productId, Long warehouseId, BigDecimal quantityDelta,
                                 String sourceReference, String reason) {
            this(productId, warehouseId, quantityDelta, sourceReference, reason,
                    null, null, null, null);
        }
    }

    public record ReturnRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @NotNull ReturnCondition condition,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate,
        Long uomId,
        Long storageLocationId
    ) {
        public enum ReturnCondition { SELLABLE, DAMAGED, QUARANTINE }

        public ReturnRequest(Long productId, Long warehouseId, BigDecimal quantity,
                             ReturnCondition condition, String sourceReference, String reason) {
            this(productId, warehouseId, quantity, condition, sourceReference, reason,
                    null, null, null, null, null);
        }
    }

    public record ReversalRequest(
        @NotBlank @Size(max = 500) String reason,
        @Size(max = 120) String sourceReference
    ) {}

    public record ApprovalDecisionRequest(@Size(max = 1000) String comments) {}

    public record TransferLineRequest(
        @NotNull Long productId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        Long uomId,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate
    ) {
        public TransferLineRequest(Long productId, BigDecimal quantity) {
            this(productId, quantity, null, null, null, null);
        }
    }

    public record TransferRequest(
        @NotNull Long sourceWarehouseId,
        @NotNull Long destinationWarehouseId,
        @NotEmpty List<@Valid TransferLineRequest> lines,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason
    ) {}

    public record CountLineRequest(
        @NotNull Long productId,
        @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal countedQuantity,
        Long lotId,
        @Size(max = 80) String lotNumber,
        LocalDate expiryDate,
        @Size(max = 500) String varianceReason
    ) {
        public CountLineRequest(Long productId, BigDecimal countedQuantity) {
            this(productId, countedQuantity, null, null, null, null);
        }
    }

    public record CreateCountRequest(
        @NotNull Long warehouseId,
        OffsetDateTime countDate,
        @Size(max = 120) String sourceReference,
        @Size(max = 1000) String notes,
        @NotEmpty List<@Valid CountLineRequest> lines
    ) {}

    public record ThresholdRequest(
        @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal lowStockThreshold
    ) {}

    public record CreateLotRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotBlank @Size(max = 80) String lotNumber,
        LocalDate expiryDate
    ) {}

    public record LotResponse(
        Long id, Long productId, String productSku, Long warehouseId,
        String lotNumber, LocalDate expiryDate, InventoryLot.Status status, OffsetDateTime createdAt
    ) {}

    public record BalanceResponse(
        Long productId, String productSku, String productName,
        Long warehouseId, String warehouseCode, String warehouseName,
        String baseUomCode, BigDecimal quantityOnHand, BigDecimal lowStockThreshold,
        OffsetDateTime updatedAt, Long lotId, String lotNumber, LocalDate expiryDate
    ) {
        public BalanceResponse(Long productId, String productSku, String productName,
                               Long warehouseId, String warehouseCode, String warehouseName,
                               String baseUomCode, BigDecimal quantityOnHand,
                               BigDecimal lowStockThreshold, OffsetDateTime updatedAt) {
            this(productId, productSku, productName, warehouseId, warehouseCode, warehouseName,
                    baseUomCode, quantityOnHand, lowStockThreshold, updatedAt, null, null, null);
        }
    }

    public record MovementResponse(
        Long id, String reference, StockMovement.Type movementType,
        Long productId, String productSku, String productName,
        Long warehouseId, String warehouseCode,
        BigDecimal quantityDelta, String baseUomCode,
        String sourceReference, String reason, StockMovement.Status status,
        String disposition, String createdByUsername, OffsetDateTime createdAt,
        Long reversalOfId, Long transferId, Long storageLocationId,
        Long lotId, String lotNumber, LocalDate expiryDate,
        Long sourceUomId, BigDecimal sourceQuantity
    ) {}

    public record TransferLineResponse(
        Long productId, String productSku, BigDecimal quantity, String baseUomCode, Long lotId
    ) {
        public static TransferLineResponse from(StockTransferLine line, String sku, String uomCode) {
            return new TransferLineResponse(line.getProductId(), sku, line.getQuantity(),
                    uomCode, line.getLotId());
        }
    }

    public record TransferResponse(
        Long id, String reference, Long sourceWarehouseId, Long destinationWarehouseId,
        StockTransfer.Status status, List<TransferLineResponse> lines,
        String sourceReference, String reason, String requestedByUsername,
        String approvedByUsername, OffsetDateTime postedAt,
        String approvalComments, OffsetDateTime submittedAt, OffsetDateTime approvedAt,
        String rejectedByUsername, String rejectionReason
    ) {}

    public record CountLineResponse(
        Long productId, String productSku, BigDecimal expectedQuantity,
        BigDecimal countedQuantity, BigDecimal varianceQuantity, Long postedMovementId,
        Long lotId, String varianceReason
    ) {
        public static CountLineResponse from(StockCountLine line, String sku) {
            return new CountLineResponse(line.getProductId(), sku, line.getExpectedQuantity(),
                    line.getCountedQuantity(), line.getVarianceQuantity(), line.getPostedMovementId(),
                    line.getLotId(), line.getVarianceReason());
        }
    }

    public record CountResponse(
        Long id, String reference, Long warehouseId, StockCount.Status status,
        String countedByUsername, String approvedByUsername, OffsetDateTime countDate,
        OffsetDateTime postedAt, String sourceReference, String notes,
        List<CountLineResponse> lines,
        String approvalComments, String rejectedByUsername, String rejectionReason
    ) {}

    public record UomTotal(String baseUomCode, BigDecimal totalQuantityOnHand) {}

    public record StockOnHandReportResponse(
        List<BalanceResponse> lines, List<UomTotal> totalsByUom, OffsetDateTime generatedAt
    ) {}

    public record ReconciliationDiscrepancy(
        Long productId, Long warehouseId, Long lotId, BigDecimal ledgerQuantity, BigDecimal balanceQuantity
    ) {}

    public record ReconciliationResponse(
        int checkedBalances, int discrepancyCount,
        List<ReconciliationDiscrepancy> discrepancies, OffsetDateTime generatedAt
    ) {}

    public record ApprovalEventResponse(
        Long id, String entityType, Long entityId, String entityReference,
        String action, String actorUsername, String comments, OffsetDateTime createdAt
    ) {}
}
