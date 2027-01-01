package com.bebone.inventory;

import com.bebone.audit.AuditService;
import com.bebone.common.InsufficientStockException;
import com.bebone.realtime.DomainEventService;
import com.bebone.security.BeboneUserDetails;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class StockLedgerService {
    private final StockMovementRepository movements;
    private final StockBalanceRepository balances;
    private final AuditService auditService;
    private final DomainEventService domainEvents;

    public StockLedgerService(StockMovementRepository movements, StockBalanceRepository balances,
                              AuditService auditService, DomainEventService domainEvents) {
        this.movements = movements;
        this.balances = balances;
        this.auditService = auditService;
        this.domainEvents = domainEvents;
    }

    public record BalanceKey(Long productId, Long warehouseId, Long lotId) {
        public BalanceKey(Long productId, Long warehouseId) {
            this(productId, warehouseId, null);
        }
    }

    public record Posting(
        StockMovement.Type movementType,
        Long productId,
        Long warehouseId,
        BigDecimal quantityDelta,
        Long baseUomId,
        String sourceReference,
        String reason,
        StockMovement.Status status,
        Long reversalOfId,
        Long transferId,
        Long storageLocationId,
        String disposition,
        Long lotId,
        Long sourceUomId,
        BigDecimal sourceQuantity
    ) {
        public static Posting of(StockMovement.Type type, Long productId, Long warehouseId,
                                 BigDecimal delta, Long baseUomId, String sourceReference, String reason) {
            return new Posting(type, productId, warehouseId, delta, baseUomId, sourceReference, reason,
                    StockMovement.Status.POSTED, null, null, null, null, null, null, null);
        }
        public Posting withStatus(StockMovement.Status status) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, transferId, storageLocationId,
                    disposition, lotId, sourceUomId, sourceQuantity);
        }
        public Posting withReversalOf(Long id) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, id, transferId, storageLocationId,
                    disposition, lotId, sourceUomId, sourceQuantity);
        }
        public Posting withTransferId(Long id) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, id, storageLocationId,
                    disposition, lotId, sourceUomId, sourceQuantity);
        }
        public Posting withStorageLocationId(Long id) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, transferId, id,
                    disposition, lotId, sourceUomId, sourceQuantity);
        }
        public Posting withDisposition(String value) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, transferId, storageLocationId,
                    value, lotId, sourceUomId, sourceQuantity);
        }
        public Posting withLotId(Long id) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, transferId, storageLocationId,
                    disposition, id, sourceUomId, sourceQuantity);
        }
        public Posting withSourceUnit(Long uomId, BigDecimal quantity) {
            return new Posting(movementType, productId, warehouseId, quantityDelta, baseUomId,
                    sourceReference, reason, status, reversalOfId, transferId, storageLocationId,
                    disposition, lotId, uomId, quantity);
        }
    }

    @Transactional
    public Map<BalanceKey, StockBalance> lockBalances(Collection<BalanceKey> keys) {
        Map<BalanceKey, StockBalance> locked = new LinkedHashMap<>();
        keys.stream().distinct()
                .sorted(Comparator.comparing(BalanceKey::productId)
                        .thenComparing(BalanceKey::warehouseId)
                        .thenComparing(k -> k.lotId() == null ? -1L : k.lotId()))
                .forEach(key -> {
                    if (key.lotId() == null) {
                        balances.insertIfAbsent(key.productId(), key.warehouseId());
                    } else {
                        balances.insertIfAbsent(key.productId(), key.warehouseId(), key.lotId());
                    }
                    StockBalance balance = (key.lotId() == null
                            ? balances.findForUpdate(key.productId(), key.warehouseId())
                            : balances.findForUpdate(key.productId(), key.warehouseId(), key.lotId()))
                            .orElseThrow(() -> new IllegalStateException("Stock balance could not be locked"));
                    locked.put(key, balance);
                });
        return locked;
    }

    @Transactional
    public StockMovement post(Posting posting) {
        return post(posting, lockBalances(java.util.List.of(
                new BalanceKey(posting.productId(), posting.warehouseId(), posting.lotId()))));
    }

    @Transactional
    public StockMovement post(Posting posting, Map<BalanceKey, StockBalance> lockedBalances) {
        BalanceKey key = new BalanceKey(posting.productId(), posting.warehouseId(), posting.lotId());
        StockBalance balance = lockedBalances.get(key);
        if (balance == null) {
            throw new IllegalStateException("Balance for " + key + " was not locked before posting");
        }
        if (posting.status() == StockMovement.Status.POSTED) {
            BigDecimal resulting = balance.getQuantityOnHand().add(posting.quantityDelta());
            if (resulting.compareTo(BigDecimal.ZERO) < 0) {
                throw new InsufficientStockException("Insufficient stock for product " + posting.productId()
                        + " in warehouse " + posting.warehouseId()
                        + (posting.lotId() == null ? "" : " lot " + posting.lotId())
                        + ": available " + balance.getQuantityOnHand().toPlainString()
                        + ", requested change " + posting.quantityDelta().toPlainString());
            }
        }
        String reference = generateReference(posting.movementType());
        StockMovement movement = movements.saveAndFlush(new StockMovement(
                reference, posting.movementType(), posting.productId(), posting.warehouseId(),
                posting.quantityDelta(), posting.baseUomId(), posting.sourceReference(), posting.reason(),
                posting.status(), actorId(), posting.reversalOfId(), posting.transferId(),
                posting.storageLocationId(), posting.disposition(), posting.lotId(),
                posting.sourceUomId(), posting.sourceQuantity()));
        if (posting.status() == StockMovement.Status.POSTED) {
            balance.credit(posting.quantityDelta());
            balances.saveAndFlush(balance);
        }
        auditService.record("STOCK_MOVEMENT_POSTED", "STOCK_MOVEMENT", reference,
                posting.movementType() + " posted", Map.of(
                        "productId", posting.productId(),
                        "warehouseId", posting.warehouseId(),
                        "lotId", posting.lotId() == null ? "" : posting.lotId(),
                        "quantityDelta", posting.quantityDelta().toPlainString(),
                        "status", posting.status().name(),
                        "sourceReference", posting.sourceReference() == null ? "" : posting.sourceReference(),
                        "reason", posting.reason() == null ? "" : posting.reason(),
                        "reversalOfId", posting.reversalOfId() == null ? "" : posting.reversalOfId()));
        domainEvents.publish("STOCK_MOVEMENT_POSTED", "STOCK_MOVEMENT", reference, posting.warehouseId(),
                posting.movementType() + " posted", Map.of(
                        "productId", posting.productId(),
                        "warehouseId", posting.warehouseId(),
                        "movementType", posting.movementType().name(),
                        "quantityDelta", posting.quantityDelta().toPlainString(),
                        "status", posting.status().name(),
                        "sourceReference", posting.sourceReference() == null ? "" : posting.sourceReference()));
        return movement;
    }

    public String generateReference(StockMovement.Type type) {
        String prefix = switch (type) {
            case RECEIPT -> "RCP";
            case ISSUE -> "ISS";
            case TRANSFER_OUT -> "TFO";
            case TRANSFER_IN -> "TFI";
            case RETURN -> "RET";
            case ADJUSTMENT -> "ADJ";
            case COUNT_VARIANCE -> "CNT";
            case REVERSAL -> "REV";
            case OPENING_BALANCE -> "OPN";
        };
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    private Long actorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails user) return user.userId();
        throw new IllegalStateException("Authenticated user required to post stock movements");
    }
}
