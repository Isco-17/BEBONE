package com.bebone.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class InventoryDtos {
    private InventoryDtos() {}

    public record StockMovementRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason,
        Long storageLocationId
    ) {}

    public record AdjustmentRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @Digits(integer = 14, fraction = 4) BigDecimal quantityDelta,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason
    ) {}

    public record ReturnRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @NotNull ReturnCondition condition,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason
    ) {
        public enum ReturnCondition { SELLABLE, DAMAGED, QUARANTINE }
    }

    public record ReversalRequest(
        @NotBlank @Size(max = 500) String reason,
        @Size(max = 120) String sourceReference
    ) {}

    public record TransferLineRequest(
        @NotNull Long productId,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity
    ) {}

    public record TransferRequest(
        @NotNull Long sourceWarehouseId,
        @NotNull Long destinationWarehouseId,
        @NotEmpty List<@Valid TransferLineRequest> lines,
        @Size(max = 120) String sourceReference,
        @NotBlank @Size(max = 500) String reason
    ) {}

    public record CountLineRequest(
        @NotNull Long productId,
        @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal countedQuantity
    ) {}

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

    public record BalanceResponse(
        Long productId, String productSku, String productName,
        Long warehouseId, String warehouseCode, String warehouseName,
        String baseUomCode, BigDecimal quantityOnHand, BigDecimal lowStockThreshold,
        OffsetDateTime updatedAt
    ) {}

    public record MovementResponse(
        Long id, String reference, StockMovement.Type movementType,
        Long productId, String productSku, String productName,
        Long warehouseId, String warehouseCode,
        BigDecimal quantityDelta, String baseUomCode,
        String sourceReference, String reason, StockMovement.Status status,
        String disposition, String createdByUsername, OffsetDateTime createdAt,
        Long reversalOfId, Long transferId, Long storageLocationId
    ) {}

    public record TransferLineResponse(
        Long productId, String productSku, BigDecimal quantity, String baseUomCode
    ) {
        public static TransferLineResponse from(StockTransferLine line, String sku, String uomCode) {
            return new TransferLineResponse(line.getProductId(), sku, line.getQuantity(), uomCode);
        }
    }

    public record TransferResponse(
        Long id, String reference, Long sourceWarehouseId, Long destinationWarehouseId,
        StockTransfer.Status status, List<TransferLineResponse> lines,
        String sourceReference, String reason, String requestedByUsername,
        String approvedByUsername, OffsetDateTime postedAt
    ) {}

    public record CountLineResponse(
        Long productId, String productSku, BigDecimal expectedQuantity,
        BigDecimal countedQuantity, BigDecimal varianceQuantity, Long postedMovementId
    ) {
        public static CountLineResponse from(StockCountLine line, String sku) {
            return new CountLineResponse(line.getProductId(), sku, line.getExpectedQuantity(),
                    line.getCountedQuantity(), line.getVarianceQuantity(), line.getPostedMovementId());
        }
    }

    public record CountResponse(
        Long id, String reference, Long warehouseId, StockCount.Status status,
        String countedByUsername, String approvedByUsername, OffsetDateTime countDate,
        OffsetDateTime postedAt, String sourceReference, String notes,
        List<CountLineResponse> lines
    ) {}

    public record UomTotal(String baseUomCode, BigDecimal totalQuantityOnHand) {}

    public record StockOnHandReportResponse(
        List<BalanceResponse> lines, List<UomTotal> totalsByUom, OffsetDateTime generatedAt
    ) {}

    public record ReconciliationDiscrepancy(
        Long productId, Long warehouseId, BigDecimal ledgerQuantity, BigDecimal balanceQuantity
    ) {}

    public record ReconciliationResponse(
        int checkedBalances, int discrepancyCount,
        List<ReconciliationDiscrepancy> discrepancies, OffsetDateTime generatedAt
    ) {}
}
