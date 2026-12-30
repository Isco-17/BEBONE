package com.bebone.procurement.goodsreceipt;

import com.bebone.audit.AuditService;
import jakarta.persistence.EntityManager;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.inventory.IdempotencyService;
import com.bebone.inventory.LotService;
import com.bebone.inventory.StockLedgerService;
import com.bebone.inventory.StockMovement;
import com.bebone.inventory.StockMovementRepository;
import com.bebone.locations.Warehouse;
import com.bebone.locations.WarehouseRepository;
import com.bebone.procurement.common.*;
import com.bebone.procurement.purchaseorder.*;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@Transactional
public class GoodsReceiptService {
    private final GoodsReceiptRepository receipts;
    private final PurchaseOrderService poService;
    private final PurchaseOrderRepository poRepository;
    private final PurchaseOrderLineRepository poLineRepository;
    private final WarehouseRepository warehouses;
    private final PermissionGuard permissions;
    private final StockLedgerService ledger;
    private final StockMovementRepository movements;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final ProcurementQuantityService quantityService;
    private final ProcurementApprovalEventRepository approvalEvents;
    private final IdempotencyService idempotencyService;
    private final ProcurementProperties properties;
    private final UserRepository users;
    private final AuditService auditService;
    private final EntityManager entityManager;
    private final LotService lotService;

    public GoodsReceiptService(GoodsReceiptRepository receipts, PurchaseOrderService poService,
                               PurchaseOrderRepository poRepository, PurchaseOrderLineRepository poLineRepository,
                               WarehouseRepository warehouses, PermissionGuard permissions,
                               StockLedgerService ledger, StockMovementRepository movements,
                               ProductRepository products, ProductService productService,
                               UnitOfMeasureRepository units, ProcurementQuantityService quantityService,
                               ProcurementApprovalEventRepository approvalEvents, IdempotencyService idempotencyService,
                               ProcurementProperties properties, UserRepository users, AuditService auditService,
                               EntityManager entityManager, LotService lotService) {
        this.receipts = receipts; this.poService = poService; this.poRepository = poRepository;
        this.poLineRepository = poLineRepository; this.warehouses = warehouses; this.permissions = permissions;
        this.ledger = ledger; this.movements = movements; this.products = products; this.productService = productService;
        this.units = units; this.quantityService = quantityService; this.approvalEvents = approvalEvents;
        this.idempotencyService = idempotencyService; this.properties = properties; this.users = users;
        this.auditService = auditService; this.entityManager = entityManager; this.lotService = lotService;
    }

    @PreAuthorize("@permissions.has('procurement:receive')")
    public GoodsReceiptDtos.GoodsReceiptResponse create(GoodsReceiptDtos.CreateGoodsReceiptRequest request) {
        PurchaseOrder po = poService.requireReceivable(request.purchaseOrderId());
        Warehouse warehouse = requireOperableWarehouse(request.warehouseId());
        boolean overrideAuthorised = validateOverrideRequest(request);
        GoodsReceipt grn = new GoodsReceipt(ProcurementReference.generate("GRN"), po.getId(), warehouse.getId(),
                trim(request.supplierDeliveryReference()), trim(request.supplierInvoiceReference()),
                actorId(), trim(request.notes()), overrideAuthorised, trim(request.overrideReason()));
        applyLines(grn, po, request.lines(), overrideAuthorised);
        GoodsReceipt saved = receipts.saveAndFlush(grn);
        audit("GOODS_RECEIPT_CREATED", saved, po.getPoNumber(), "Goods receipt created",
                Map.of("status", saved.getStatus().name(), "overDeliveryOverride", saved.isOverDeliveryOverride()));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public PageResponse<GoodsReceiptDtos.GoodsReceiptResponse> list(Long purchaseOrderId, GoodsReceipt.Status status, Pageable pageable) {
        Specification<GoodsReceipt> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (purchaseOrderId != null) predicates.add(cb.equal(root.get("purchaseOrderId"), purchaseOrderId));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            predicates.add(root.get("warehouseId").in(permissions.accessibleWarehouseIds()));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<GoodsReceipt> page = receipts.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public GoodsReceiptDtos.GoodsReceiptResponse get(Long id) { return toResponse(requireVisible(id)); }

    @PreAuthorize("@permissions.has('procurement:receive')")
    public GoodsReceiptDtos.GoodsReceiptResponse submit(Long id, GoodsReceiptDtos.DecisionRequest request) {
        GoodsReceipt grn = requireVisible(id);
        requireOperableWarehouse(grn.getWarehouseId());
        if (grn.getStatus() != GoodsReceipt.Status.DRAFT) throw new ConflictException("Only draft GRNs can be submitted");
        grn.submit();
        recordApproval(grn, "SUBMITTED", trim(request == null ? null : request.reason()), "RECEIPT");
        audit("GOODS_RECEIPT_SUBMITTED", grn, poNumber(grn.getPurchaseOrderId()), "Goods receipt submitted", Map.of());
        return toResponse(grn);
    }

    @PreAuthorize("@permissions.has('procurement:receive')")
    public GoodsReceiptDtos.GoodsReceiptResponse post(Long id, String idempotencyKey) {
        GoodsReceipt grn = requireVisible(id);
        if (!(grn.getStatus() == GoodsReceipt.Status.DRAFT || grn.getStatus() == GoodsReceipt.Status.SUBMITTED)) {
            throw new ConflictException("Only draft or submitted GRNs can be posted");
        }
        requireOperableWarehouse(grn.getWarehouseId());
        PurchaseOrder lockedPo = poRepository.findByIdForUpdate(grn.getPurchaseOrderId())
                .orElseThrow(() -> new NotFoundException("Purchase order not found"));
        entityManager.refresh(lockedPo);
        PurchaseOrder po = poService.requireReceivable(lockedPo.getId());
        if (grn.isOverDeliveryOverride() && !permissions.has("procurement:override")) {
            throw new ForbiddenException("Over-delivery override is no longer authorised for this user");
        }
        idempotencyService.register(idempotencyKey, "GRN_POST", postPayload(grn), grn.getGrnNumber());

        // lock PO lines in deterministic order to prevent concurrent over-receipt
        List<PurchaseOrderLine> poLines = po.getLines().stream()
                .sorted(Comparator.comparing(PurchaseOrderLine::getProductId).thenComparing(PurchaseOrderLine::getId))
                .toList();
        Map<Long, PurchaseOrderLine> poLineMap = new HashMap<>();
        for (PurchaseOrderLine l : poLines) {
            PurchaseOrderLine locked = poLineRepository.findByIdForUpdate(l.getId()).orElseThrow();
            poLineMap.put(locked.getId(), locked);
        }

        for (GoodsReceiptLine line : grn.getLines()) {
            PurchaseOrderLine poLine = poLineMap.get(line.getPurchaseOrderLineId());
            if (poLine == null) throw new ConflictException("GRN line references a PO line not on the selected purchase order");
            if (!Objects.equals(poLine.getProductId(), line.getProductId())) {
                throw new ConflictException("GRN line product does not match purchase order line");
            }
            BigDecimal delivered = nvl(line.getDeliveredQuantity());
            BigDecimal accepted = nvl(line.getAcceptedQuantity());
            BigDecimal rejected = nvl(line.getRejectedQuantity());
            if (delivered.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Delivered quantity must be greater than zero");
            if (accepted.add(rejected).compareTo(delivered) > 0) {
                throw new ConflictException("Accepted plus rejected quantity cannot exceed delivered quantity");
            }
            if (rejected.compareTo(BigDecimal.ZERO) > 0 && (line.getRejectionReason() == null || line.getRejectionReason().isBlank())) {
                throw new IllegalArgumentException("Rejection reason is required when rejected quantity is greater than zero");
            }
            BigDecimal deliveredBase = quantityService.toBaseQuantity(line.getProductId(), line.getUomId(), delivered);
            BigDecimal acceptedBase = quantityService.toBaseQuantity(line.getProductId(), line.getUomId(), accepted);
            BigDecimal outstanding = poLine.outstandingQuantity();
            if (deliveredBase.compareTo(outstanding) > 0 && !grn.isOverDeliveryOverride()) {
                throw new ConflictException("Delivered quantity exceeds outstanding PO quantity; authorised over-delivery override required");
            }
            if (acceptedBase.compareTo(outstanding) > 0) {
                throw new ConflictException("Accepted quantity exceeds outstanding PO quantity for product " + line.getProductId());
            }
            line.setBaseQuantity(acceptedBase);
        }

        for (GoodsReceiptLine line : grn.getLines()) {
            PurchaseOrderLine poLine = poLineMap.get(line.getPurchaseOrderLineId());
            BigDecimal acceptedBase = line.getBaseQuantity();
            if (acceptedBase.compareTo(BigDecimal.ZERO) > 0) {
                productService.assertActiveForNewTransaction(line.getProductId());
                Product product = products.findById(line.getProductId()).orElseThrow(() -> new NotFoundException("Product not found"));
                Long lotId = lotService.resolveInboundLot(product.getId(), grn.getWarehouseId(),
                        line.getLotId(), line.getLotNumber(), line.getExpiryDate());
                line.setLotId(lotId);
                StockMovement movement = ledger.post(StockLedgerService.Posting.of(
                        StockMovement.Type.RECEIPT,
                        product.getId(),
                        grn.getWarehouseId(),
                        acceptedBase,
                        product.getBaseUomId(),
                        grn.getGrnNumber(),
                        "GRN " + grn.getGrnNumber() + " for PO " + po.getPoNumber())
                        .withLotId(lotId));
                line.setInventoryMovementId(movement.getId());
                poLine.addReceived(acceptedBase);
            }
        }

        refreshPoStatus(po);
        grn.post(actorId());
        recordApproval(grn, "POSTED", null, "RECEIPT");
        audit("GOODS_RECEIPT_POSTED", grn, po.getPoNumber(), "Goods receipt posted to inventory",
                Map.of("poStatus", po.getStatus().name(), "warehouseId", grn.getWarehouseId()));
        return toResponse(grn);
    }

    @PreAuthorize("@permissions.has('procurement:override')")
    public GoodsReceiptDtos.GoodsReceiptResponse reverse(Long id, GoodsReceiptDtos.DecisionRequest request) {
        if (!properties.isAllowPostedGrnReversal()) {
            throw new ForbiddenException("Posted goods receipt reversal is disabled");
        }
        GoodsReceipt grn = requireVisible(id);
        if (grn.getStatus() != GoodsReceipt.Status.POSTED) {
            throw new ConflictException("Only posted GRNs can be reversed");
        }
        requireOperableWarehouse(grn.getWarehouseId());
        String reason = trim(request == null ? null : request.reason());
        if (reason == null) throw new IllegalArgumentException("A reversal reason is required");
        PurchaseOrder po = poRepository.findByIdForUpdate(grn.getPurchaseOrderId())
                .orElseThrow(() -> new NotFoundException("Purchase order not found"));
        entityManager.refresh(po);
        Map<Long, PurchaseOrderLine> poLineMap = new HashMap<>();
        List<PurchaseOrderLine> poLines = po.getLines().stream()
                .sorted(Comparator.comparing(PurchaseOrderLine::getProductId).thenComparing(PurchaseOrderLine::getId))
                .toList();
        for (PurchaseOrderLine l : poLines) {
            poLineMap.put(l.getId(), poLineRepository.findByIdForUpdate(l.getId()).orElseThrow());
        }

        for (GoodsReceiptLine line : grn.getLines()) {
            BigDecimal acceptedBase = line.getBaseQuantity() != null ? line.getBaseQuantity()
                    : quantityService.toBaseQuantity(line.getProductId(), line.getUomId(), nvl(line.getAcceptedQuantity()));
            if (acceptedBase.compareTo(BigDecimal.ZERO) <= 0) continue;
            PurchaseOrderLine poLine = poLineMap.get(line.getPurchaseOrderLineId());
            if (poLine == null) throw new ConflictException("GRN line references a PO line not on the selected purchase order");
            Product product = products.findById(line.getProductId()).orElseThrow(() -> new NotFoundException("Product not found"));
            StockMovement reversal = ledger.post(StockLedgerService.Posting.of(
                    StockMovement.Type.REVERSAL,
                    product.getId(),
                    grn.getWarehouseId(),
                    acceptedBase.negate(),
                    product.getBaseUomId(),
                    grn.getGrnNumber(),
                    "Reversal of GRN " + grn.getGrnNumber() + ": " + reason)
                    .withLotId(line.getLotId())
                    .withReversalOf(line.getInventoryMovementId()));
            line.setReversalMovementId(reversal.getId());
            poLine.subtractReceived(acceptedBase);
        }
        refreshPoStatus(po);
        grn.reverse(actorId(), reason);
        recordApproval(grn, "REVERSED", reason, "REVERSAL");
        audit("GOODS_RECEIPT_REVERSED", grn, po.getPoNumber(), "Posted goods receipt reversed",
                Map.of("reason", reason, "poStatus", po.getStatus().name()));
        return toResponse(grn);
    }

    @PreAuthorize("@permissions.has('procurement:receive')")
    public GoodsReceiptDtos.GoodsReceiptResponse reject(Long id, GoodsReceiptDtos.DecisionRequest request) {
        GoodsReceipt grn = requireVisible(id);
        requireOperableWarehouse(grn.getWarehouseId());
        if (!(grn.getStatus() == GoodsReceipt.Status.DRAFT || grn.getStatus() == GoodsReceipt.Status.SUBMITTED)) {
            throw new ConflictException("Only draft or submitted GRNs can be rejected");
        }
        String reason = trim(request == null ? null : request.reason());
        if (reason == null) throw new IllegalArgumentException("A rejection reason is required");
        grn.reject(reason);
        recordApproval(grn, "REJECTED", reason, "RECEIPT");
        audit("GOODS_RECEIPT_REJECTED", grn, poNumber(grn.getPurchaseOrderId()), "Goods receipt rejected", Map.of("reason", reason));
        return toResponse(grn);
    }

    public boolean canViewWarehouse(Long warehouseId) { return permissions.accessibleWarehouseIds().contains(warehouseId); }

    public GoodsReceipt require(Long id) { return receipts.findById(id).orElseThrow(() -> new NotFoundException("Goods receipt not found")); }

    private GoodsReceipt requireVisible(Long id) {
        GoodsReceipt grn = require(id);
        if (!canViewWarehouse(grn.getWarehouseId())) {
            throw new ForbiddenException("You do not have access to the warehouse for this goods receipt");
        }
        return grn;
    }

    private Warehouse requireOperableWarehouse(Long warehouseId) {
        Warehouse warehouse = warehouses.findById(warehouseId).orElseThrow(() -> new NotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) throw new ConflictException("Warehouse is inactive");
        if (!permissions.canOperateWarehouse(warehouseId)) {
            throw new ForbiddenException("You do not have operating access to warehouse " + warehouse.getCode());
        }
        return warehouse;
    }

    private boolean validateOverrideRequest(GoodsReceiptDtos.CreateGoodsReceiptRequest request) {
        if (!Boolean.TRUE.equals(request.overDeliveryOverride())) return false;
        if (!properties.isAllowOverDeliveryOverride()) {
            throw new ForbiddenException("Over-delivery override is disabled");
        }
        if (!permissions.has("procurement:override")) {
            throw new ForbiddenException("You are not authorised to approve an over-delivery override");
        }
        String reason = trim(request.overrideReason());
        if (reason == null) throw new IllegalArgumentException("An override reason is required");
        return true;
    }

    private void applyLines(GoodsReceipt grn, PurchaseOrder po,
                            List<GoodsReceiptDtos.LineRequest> requests, boolean overrideAuthorised) {
        Set<Long> seen = new HashSet<>();
        Map<Long, PurchaseOrderLine> poLines = new HashMap<>();
        for (PurchaseOrderLine l : po.getLines()) poLines.put(l.getId(), l);
        for (GoodsReceiptDtos.LineRequest line : requests) {
            if (!seen.add(line.purchaseOrderLineId())) throw new IllegalArgumentException("Duplicate PO line in GRN: " + line.purchaseOrderLineId());
            PurchaseOrderLine poLine = poLines.get(line.purchaseOrderLineId());
            if (poLine == null) throw new IllegalArgumentException("PO line does not belong to the selected purchase order");
            BigDecimal delivered = nvl(line.deliveredQuantity());
            BigDecimal accepted = nvl(line.acceptedQuantity());
            BigDecimal rejected = nvl(line.rejectedQuantity());
            if (delivered.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Delivered quantity must be greater than zero");
            if (accepted.add(rejected).compareTo(delivered) > 0) {
                throw new IllegalArgumentException("Accepted plus rejected quantity cannot exceed delivered quantity");
            }
            if (rejected.compareTo(BigDecimal.ZERO) > 0 && (line.rejectionReason() == null || line.rejectionReason().isBlank())) {
                throw new IllegalArgumentException("Rejection reason is required when rejected quantity is greater than zero");
            }
            BigDecimal deliveredBase = quantityService.toBaseQuantity(poLine.getProductId(), line.uomId(), delivered);
            BigDecimal acceptedBase = quantityService.toBaseQuantity(poLine.getProductId(), line.uomId(), accepted);
            BigDecimal outstanding = poLine.outstandingQuantity();
            if (deliveredBase.compareTo(outstanding) > 0 && !overrideAuthorised) {
                throw new ConflictException("Delivered quantity exceeds outstanding PO quantity; authorised over-delivery override required");
            }
            if (acceptedBase.compareTo(outstanding) > 0) {
                throw new ConflictException("Accepted quantity exceeds outstanding PO quantity");
            }
            Long uomId = line.uomId() == null ? poLine.getBaseUomId() : line.uomId();
            GoodsReceiptLine grnLine = new GoodsReceiptLine(poLine.getId(), poLine.getProductId(), delivered, accepted, rejected,
                    uomId, acceptedBase, trim(line.rejectionReason()), trim(line.lotNumber()), line.expiryDate());
            if (line.lotId() != null) grnLine.setLotId(line.lotId());
            grn.addLine(grnLine);
        }
        if (overrideAuthorised && grn.getLines().stream().noneMatch(l ->
                quantityService.toBaseQuantity(l.getProductId(), l.getUomId(), l.getDeliveredQuantity())
                        .compareTo(poLines.get(l.getPurchaseOrderLineId()).outstandingQuantity()) > 0)) {
            throw new IllegalArgumentException("Over-delivery override was requested but no line exceeds the outstanding quantity");
        }
    }

    private void refreshPoStatus(PurchaseOrder po) {
        boolean allReceived = po.getLines().stream().allMatch(l -> l.outstandingQuantity().compareTo(BigDecimal.ZERO) <= 0);
        boolean anyReceived = po.getLines().stream().anyMatch(l -> l.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0);
        if (allReceived) po.markFullyReceived();
        else if (anyReceived) po.markPartiallyReceived();
        else po.markIssued();
    }

    private Map<String, Object> postPayload(GoodsReceipt grn) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("grnId", grn.getId());
        payload.put("grnNumber", grn.getGrnNumber());
        payload.put("warehouseId", grn.getWarehouseId());
        payload.put("lines", grn.getLines().stream().map(l -> Map.of(
                "poLineId", l.getPurchaseOrderLineId(),
                "delivered", nvl(l.getDeliveredQuantity()).toPlainString(),
                "accepted", nvl(l.getAcceptedQuantity()).toPlainString(),
                "rejected", nvl(l.getRejectedQuantity()).toPlainString(),
                "uomId", l.getUomId() == null ? "" : l.getUomId(),
                "lotNumber", l.getLotNumber() == null ? "" : l.getLotNumber(),
                "expiryDate", l.getExpiryDate() == null ? "" : l.getExpiryDate().toString())).toList());
        return payload;
    }

    private void recordApproval(GoodsReceipt grn, String action, String comment, String stage) {
        approvalEvents.save(new ProcurementApprovalEvent("GOODS_RECEIPT", grn.getId(), grn.getGrnNumber(),
                action, actorId(), actorUsername(), comment, stage));
    }
    private void audit(String action, GoodsReceipt grn, String poNumber, String summary, Map<String, Object> details) {
        Map<String, Object> payload = new LinkedHashMap<>(details);
        payload.put("grnNumber", grn.getGrnNumber()); payload.put("grnId", grn.getId()); payload.put("poNumber", poNumber);
        auditService.record(action, "GOODS_RECEIPT", String.valueOf(grn.getId()), summary, payload);
    }

    public GoodsReceiptDtos.GoodsReceiptResponse toResponse(GoodsReceipt grn) {
        PurchaseOrder po = poRepository.findById(grn.getPurchaseOrderId()).orElse(null);
        Warehouse wh = warehouses.findById(grn.getWarehouseId()).orElse(null);
        List<GoodsReceiptDtos.LineResponse> lines = grn.getLines().stream().map(line -> {
            Product p = products.findById(line.getProductId()).orElse(null);
            String uomCode = line.getUomId() == null ? null : units.findById(line.getUomId()).map(u -> u.getCode()).orElse(null);
            String mvRef = line.getInventoryMovementId() == null ? null : movements.findById(line.getInventoryMovementId()).map(StockMovement::getReference).orElse(null);
            String revRef = line.getReversalMovementId() == null ? null : movements.findById(line.getReversalMovementId()).map(StockMovement::getReference).orElse(null);
            return new GoodsReceiptDtos.LineResponse(line.getId(), line.getPurchaseOrderLineId(), line.getProductId(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    line.getDeliveredQuantity(), line.getAcceptedQuantity(), line.getRejectedQuantity(),
                    line.getUomId(), uomCode, line.getBaseQuantity(), line.getRejectionReason(),
                    line.getInventoryMovementId(), mvRef, line.getReversalMovementId(), revRef,
                    line.getLotId(), line.getLotNumber(), line.getExpiryDate());
        }).toList();
        return new GoodsReceiptDtos.GoodsReceiptResponse(grn.getId(), grn.getGrnNumber(), grn.getPurchaseOrderId(),
                po == null ? null : po.getPoNumber(), grn.getWarehouseId(), wh == null ? null : wh.getCode(),
                grn.getSupplierDeliveryReference(), grn.getSupplierInvoiceReference(),
                grn.getReceivedBy(), username(grn.getReceivedBy()), grn.getReceivedAt(),
                grn.getStatus(), grn.getNotes(), grn.getSubmittedAt(), grn.getPostedBy(), username(grn.getPostedBy()),
                grn.getPostedAt(), grn.isOverDeliveryOverride(), grn.getOverrideReason(),
                grn.getRejectionReason(), grn.getReversalReason(),
                grn.getReversedBy(), username(grn.getReversedBy()), grn.getReversedAt(),
                grn.getReversalOfId(), grn.getCreatedAt(), grn.getUpdatedAt(), lines);
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        throw new ForbiddenException("Authentication required");
    }
    private String actorUsername() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.getUsername();
        return null;
    }
    private String username(Long id) { return id == null ? null : users.findById(id).map(u -> u.getUsername()).orElse(null); }
    private String poNumber(Long poId) { return poRepository.findById(poId).map(PurchaseOrder::getPoNumber).orElse(null); }
    private String trim(String v) { return v == null || v.isBlank() ? null : v.trim(); }
    private BigDecimal nvl(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
