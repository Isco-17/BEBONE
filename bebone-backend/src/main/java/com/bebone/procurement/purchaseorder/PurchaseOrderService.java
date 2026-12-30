package com.bebone.procurement.purchaseorder;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.ProductService;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.procurement.common.ProcurementApprovalEvent;
import com.bebone.procurement.common.ProcurementApprovalEventRepository;
import com.bebone.procurement.common.ProcurementProperties;
import com.bebone.procurement.common.ProcurementReference;
import com.bebone.procurement.requisition.PurchaseRequisition;
import com.bebone.procurement.requisition.PurchaseRequisitionRepository;
import com.bebone.procurement.requisition.PurchaseRequisitionService;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.supplier.Supplier;
import com.bebone.supplier.SupplierRepository;
import com.bebone.supplier.SupplierService;
import com.bebone.users.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
@Transactional
public class PurchaseOrderService {
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository lines;
    private final SupplierService supplierService;
    private final SupplierRepository suppliers;
    private final PurchaseRequisitionService requisitionService;
    private final PurchaseRequisitionRepository requisitions;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final ProcurementApprovalEventRepository approvalEvents;
    private final UserRepository users;
    private final AuditService auditService;
    private final ProcurementProperties properties;
    private final PermissionGuard permissions;

    public PurchaseOrderService(PurchaseOrderRepository orders, PurchaseOrderLineRepository lines,
                                SupplierService supplierService, SupplierRepository suppliers,
                                PurchaseRequisitionService requisitionService, PurchaseRequisitionRepository requisitions,
                                ProductRepository products, ProductService productService,
                                UnitOfMeasureRepository units, ProcurementApprovalEventRepository approvalEvents,
                                UserRepository users, AuditService auditService, ProcurementProperties properties,
                                PermissionGuard permissions) {
        this.orders = orders; this.lines = lines; this.supplierService = supplierService; this.suppliers = suppliers;
        this.requisitionService = requisitionService; this.requisitions = requisitions; this.products = products;
        this.productService = productService; this.units = units; this.approvalEvents = approvalEvents;
        this.users = users; this.auditService = auditService; this.properties = properties; this.permissions = permissions;
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse create(PurchaseOrderDtos.CreatePurchaseOrderRequest request) {
        authorizeDirectPurchase(request.requisitionId());
        Supplier supplier = supplierService.requireActive(request.supplierId());
        PurchaseRequisition req = resolveRequisition(request.requisitionId());
        validateCurrency(request.currencyCode());
        LocalDate orderDate = request.orderDate() == null ? LocalDate.now() : request.orderDate();
        PurchaseOrder po = new PurchaseOrder(ProcurementReference.generate("PO"), supplier.getId(),
                req == null ? null : req.getId(), orderDate, request.expectedDeliveryDate(),
                request.currencyCode().trim().toUpperCase(), trim(request.notes()), trim(request.sourceReference()), actorId());
        po.setTaxRatePercent(properties.getTaxRatePercent());
        po.setSupplierInvoiceReference(trim(request.supplierInvoiceReference()));
        applyLines(po, request.lines());
        po.recalculateTotals();
        PurchaseOrder saved = orders.saveAndFlush(po);
        if (req != null) {
            req.markConverted(saved.getId());
            auditService.record("PURCHASE_REQUISITION_CONVERTED", "PURCHASE_REQUISITION", String.valueOf(req.getId()),
                    "Requisition converted to PO", Map.of("poNumber", saved.getPoNumber(), "poId", saved.getId()));
        }
        audit("PURCHASE_ORDER_CREATED", saved, "Purchase order created",
                Map.of("status", saved.getStatus().name(), "taxRatePercent", saved.getTaxRatePercent().toPlainString()));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderDtos.PurchaseOrderResponse> list(PurchaseOrder.Status status, Long supplierId, Pageable pageable) {
        Specification<PurchaseOrder> spec = (root, q, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (supplierId != null) predicates.add(cb.equal(root.get("supplierId"), supplierId));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<PurchaseOrder> page = orders.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public PurchaseOrderDtos.PurchaseOrderResponse get(Long id) { return toResponse(require(id)); }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse update(Long id, PurchaseOrderDtos.CreatePurchaseOrderRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() != PurchaseOrder.Status.DRAFT) throw new ConflictException("Only draft purchase orders can be edited");
        authorizeDirectPurchase(request.requisitionId());
        Supplier supplier = supplierService.requireActive(request.supplierId());
        PurchaseRequisition req = resolveRequisition(request.requisitionId());
        validateCurrency(request.currencyCode());
        if (po.getRequisitionId() != null && request.requisitionId() != null && !po.getRequisitionId().equals(request.requisitionId())) {
            throw new ConflictException("Purchase order requisition link cannot be changed after creation");
        }
        if (po.getRequisitionId() == null && req != null) req.markConverted(po.getId());
        po.update(supplier.getId(), req == null ? po.getRequisitionId() : req.getId(),
                request.orderDate() == null ? po.getOrderDate() : request.orderDate(),
                request.expectedDeliveryDate(), request.currencyCode().trim().toUpperCase(),
                trim(request.notes()), trim(request.sourceReference()), trim(request.supplierInvoiceReference()));
        po.clearLines();
        applyLines(po, request.lines());
        po.recalculateTotals();
        audit("PURCHASE_ORDER_UPDATED", po, "Purchase order updated", Map.of("status", po.getStatus().name()));
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse submit(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() != PurchaseOrder.Status.DRAFT) throw new ConflictException("Only draft purchase orders can be submitted for approval");
        if (po.getLines().isEmpty()) throw new ConflictException("Purchase order must have at least one line");
        supplierService.requireActive(po.getSupplierId());
        po.submitForApproval();
        recordApproval(po, "SUBMITTED", trim(request == null ? null : request.comment()), "APPROVAL");
        audit("PURCHASE_ORDER_SUBMITTED", po, "Purchase order submitted for approval", Map.of());
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:approve')")
    public PurchaseOrderDtos.PurchaseOrderResponse approve(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() != PurchaseOrder.Status.PENDING_APPROVAL) throw new ConflictException("Only pending approval purchase orders can be approved");
        ensureNotSelf(po.getCreatedBy());
        ensureApprovalAuthority(po);
        supplierService.requireActive(po.getSupplierId());
        po.approve(actorId());
        recordApproval(po, "APPROVED", trim(request == null ? null : request.comment()), "APPROVAL");
        audit("PURCHASE_ORDER_APPROVED", po, "Purchase order approved", Map.of("totalAmount", po.getTotalAmount().toPlainString()));
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:approve')")
    public PurchaseOrderDtos.PurchaseOrderResponse reject(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() != PurchaseOrder.Status.PENDING_APPROVAL) throw new ConflictException("Only pending approval purchase orders can be rejected");
        ensureNotSelf(po.getCreatedBy());
        String comment = trim(request == null ? null : request.comment());
        if (comment == null) throw new IllegalArgumentException("A comment is required to reject a purchase order");
        po.returnForCorrection();
        recordApproval(po, "REJECTED", comment, "APPROVAL");
        audit("PURCHASE_ORDER_REJECTED", po, "Purchase order returned for correction", Map.of("reason", comment));
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse issue(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() != PurchaseOrder.Status.APPROVED) throw new ConflictException("Only approved purchase orders can be issued");
        supplierService.requireActive(po.getSupplierId());
        po.issue(actorId());
        recordApproval(po, "ISSUED", trim(request == null ? null : request.comment()), "ISSUE");
        audit("PURCHASE_ORDER_ISSUED", po, "Purchase order issued", Map.of());
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse amend(Long id, PurchaseOrderDtos.AmendPurchaseOrderRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() == PurchaseOrder.Status.CLOSED || po.getStatus() == PurchaseOrder.Status.CANCELLED
                || po.getStatus() == PurchaseOrder.Status.FULLY_RECEIVED) {
            throw new ConflictException("Purchase order cannot be amended in its current state");
        }
        String reason = trim(request.reason());
        if (reason == null) throw new IllegalArgumentException("A reason is required to amend a purchase order");
        boolean postApproval = po.getStatus() == PurchaseOrder.Status.APPROVED
                || po.getStatus() == PurchaseOrder.Status.ISSUED
                || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED;
        authorizeDirectPurchase(po.getRequisitionId() == null ? null : po.getRequisitionId());
        supplierService.requireActive(po.getSupplierId());
        validateCurrency(po.getCurrencyCode());

        Map<Long, PurchaseOrderLine> existingByProduct = new HashMap<>();
        for (PurchaseOrderLine line : po.getLines()) existingByProduct.put(line.getProductId(), line);
        Set<Long> requestedProducts = new HashSet<>();
        for (PurchaseOrderDtos.LineRequest reqLine : request.lines()) {
            if (!requestedProducts.add(reqLine.productId())) {
                throw new IllegalArgumentException("Duplicate product in PO lines: " + reqLine.productId());
            }
            PurchaseOrderLine existing = existingByProduct.get(reqLine.productId());
            if (existing != null && existing.getReceivedQuantity().compareTo(reqLine.orderedQuantity()) > 0) {
                throw new ConflictException("Ordered quantity cannot be reduced below the quantity already received");
            }
        }
        for (PurchaseOrderLine existing : po.getLines()) {
            if (!requestedProducts.contains(existing.getProductId())
                    && existing.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0) {
                throw new ConflictException("PO line with received quantity cannot be removed by amendment");
            }
        }

        po.setSupplierInvoiceReference(trim(request.supplierInvoiceReference()));
        po.update(po.getSupplierId(), po.getRequisitionId(), po.getOrderDate(), request.expectedDeliveryDate(),
                po.getCurrencyCode(), trim(request.notes()), po.getSourceReference(), po.getSupplierInvoiceReference());
        po.getLines().removeIf(line -> !requestedProducts.contains(line.getProductId()));
        for (PurchaseOrderDtos.LineRequest reqLine : request.lines()) {
            validateLineValues(reqLine);
            PurchaseOrderLine existing = existingByProduct.get(reqLine.productId());
            if (existing != null) {
                existing.amend(reqLine.orderedQuantity(), reqLine.unitPrice(), reqLine.baseUomId(), trim(reqLine.notes()));
            } else {
                po.addLine(new PurchaseOrderLine(reqLine.productId(), reqLine.orderedQuantity(), reqLine.unitPrice(),
                        reqLine.baseUomId(), trim(reqLine.notes())));
            }
        }
        po.recalculateTotals();
        if (postApproval) {
            po.submitForApproval();
            recordApproval(po, "AMENDMENT_PENDING_APPROVAL", reason, "AMENDMENT");
        }
        po.recordAmendment();
        recordApproval(po, "AMENDED", reason, "AMENDMENT");
        audit("PURCHASE_ORDER_AMENDED", po, "Purchase order amended",
                Map.of("reason", reason, "amendmentCount", po.getAmendmentCount(), "requiresReapproval", postApproval));
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse close(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (!(po.getStatus() == PurchaseOrder.Status.APPROVED || po.getStatus() == PurchaseOrder.Status.ISSUED
                || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED)) {
            throw new ConflictException("Only approved, issued or partially received purchase orders can be closed");
        }
        String reason = trim(request == null ? null : request.reason() != null ? request.reason() : request.comment());
        if (reason == null) throw new IllegalArgumentException("A reason is required to close a purchase order");
        po.close(actorId(), reason);
        for (PurchaseOrderLine line : po.getLines()) {
            if (line.outstandingQuantity().compareTo(BigDecimal.ZERO) > 0) line.markCancelled();
        }
        recordApproval(po, "CLOSED", reason, "CLOSE");
        audit("PURCHASE_ORDER_CLOSED", po, "Purchase order closed", Map.of("reason", reason));
        return toResponse(po);
    }

    @PreAuthorize("@permissions.has('procurement:manage')")
    public PurchaseOrderDtos.PurchaseOrderResponse cancel(Long id, PurchaseOrderDtos.DecisionRequest request) {
        PurchaseOrder po = require(id);
        if (po.getStatus() == PurchaseOrder.Status.CANCELLED || po.getStatus() == PurchaseOrder.Status.CLOSED
                || po.getStatus() == PurchaseOrder.Status.FULLY_RECEIVED || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED) {
            throw new ConflictException("Purchase order cannot be cancelled in its current state");
        }
        boolean hasReceipts = po.getLines().stream().anyMatch(l -> l.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0);
        if (hasReceipts) throw new ConflictException("Purchase order with received quantities cannot be cancelled");
        String reason = trim(request == null ? null : request.reason() != null ? request.reason() : request.comment());
        if (reason == null) throw new IllegalArgumentException("A cancellation reason is required");
        po.cancel(actorId(), reason);
        recordApproval(po, "CANCELLED", reason, "CANCEL");
        audit("PURCHASE_ORDER_CANCELLED", po, "Purchase order cancelled", Map.of("reason", reason));
        return toResponse(po);
    }

    public PurchaseOrder requireReceivable(Long id) {
        PurchaseOrder po = require(id);
        if (!(po.getStatus() == PurchaseOrder.Status.ISSUED || po.getStatus() == PurchaseOrder.Status.PARTIALLY_RECEIVED)) {
            throw new ConflictException("Goods can only be received against an issued or partially received purchase order");
        }
        return po;
    }

    public PurchaseOrder require(Long id) {
        return orders.findById(id).orElseThrow(() -> new NotFoundException("Purchase order not found"));
    }

    private void authorizeDirectPurchase(Long requisitionId) {
        if (requisitionId != null) return;
        if (!properties.isAllowDirectPurchase()) {
            throw new ForbiddenException("Direct purchase without an approved requisition is disabled");
        }
        if (!permissions.has("procurement:direct_purchase")) {
            throw new ForbiddenException("You are not authorised to create a direct purchase order");
        }
    }

    private void validateCurrency(String currencyCode) {
        String expected = properties.getOperatingCurrency().trim().toUpperCase();
        if (currencyCode == null || !expected.equals(currencyCode.trim().toUpperCase())) {
            throw new IllegalArgumentException("Currency must match the agreed operating currency " + expected);
        }
    }

    private void ensureApprovalAuthority(PurchaseOrder po) {
        if (properties.getHighValueThreshold() != null
                && po.getTotalAmount().compareTo(properties.getHighValueThreshold()) > 0
                && !permissions.has("procurement:approve_high_value")) {
            throw new ForbiddenException("Purchase order exceeds approval threshold and requires high-value approval authority");
        }
    }

    private PurchaseRequisition resolveRequisition(Long requisitionId) {
        if (requisitionId == null) return null;
        PurchaseRequisition req = requisitionService.requireApproved(requisitionId);
        if (req.getConvertedPoId() != null) {
            throw new ConflictException("Purchase requisition has already been converted to a purchase order");
        }
        return req;
    }

    private void applyLines(PurchaseOrder po, List<PurchaseOrderDtos.LineRequest> lineRequests) {
        Set<Long> seen = new HashSet<>();
        for (PurchaseOrderDtos.LineRequest line : lineRequests) {
            if (!seen.add(line.productId())) throw new IllegalArgumentException("Duplicate product in PO lines: " + line.productId());
            validateLineValues(line);
            po.addLine(new PurchaseOrderLine(line.productId(), line.orderedQuantity(), line.unitPrice(), line.baseUomId(), trim(line.notes())));
        }
    }

    private void validateLineValues(PurchaseOrderDtos.LineRequest line) {
        if (line.orderedQuantity() == null || line.orderedQuantity().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("orderedQuantity must be greater than zero");
        if (line.unitPrice() == null || line.unitPrice().compareTo(BigDecimal.ZERO) < 0)
            throw new IllegalArgumentException("unitPrice must not be negative");
        productService.assertActiveForNewTransaction(line.productId());
        Product product = products.findById(line.productId()).orElseThrow(() -> new NotFoundException("Product not found"));
        if (!Objects.equals(product.getBaseUomId(), line.baseUomId()))
            throw new IllegalArgumentException("baseUomId must match the product base unit of measure");
        units.findById(line.baseUomId()).orElseThrow(() -> new IllegalArgumentException("Unit of measure not found"));
    }

    private void recordApproval(PurchaseOrder po, String action, String comment, String stage) {
        approvalEvents.save(new ProcurementApprovalEvent("PURCHASE_ORDER", po.getId(), po.getPoNumber(),
                action, actorId(), actorUsername(), comment, stage));
    }
    private void audit(String action, PurchaseOrder po, String summary, Map<String, Object> details) {
        Map<String, Object> payload = new LinkedHashMap<>(details);
        payload.put("poNumber", po.getPoNumber()); payload.put("poId", po.getId());
        auditService.record(action, "PURCHASE_ORDER", String.valueOf(po.getId()), summary, payload);
    }

    public PurchaseOrderDtos.PurchaseOrderResponse toResponse(PurchaseOrder po) {
        Supplier supplier = suppliers.findById(po.getSupplierId()).orElse(null);
        String reqNumber = po.getRequisitionId() == null ? null : requisitions.findById(po.getRequisitionId()).map(PurchaseRequisition::getRequisitionNumber).orElse(null);
        List<PurchaseOrderDtos.LineResponse> lineResponses = po.getLines().stream().map(line -> {
            Product p = products.findById(line.getProductId()).orElse(null);
            String uom = units.findById(line.getBaseUomId()).map(u -> u.getCode()).orElse(null);
            return new PurchaseOrderDtos.LineResponse(line.getId(), line.getProductId(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    line.getOrderedQuantity(), line.getReceivedQuantity(), line.outstandingQuantity(),
                    line.getUnitPrice(), line.getBaseUomId(), uom, line.getLineTotal(), line.getLineStatus(), line.getNotes());
        }).toList();
        return new PurchaseOrderDtos.PurchaseOrderResponse(po.getId(), po.getPoNumber(), po.getSupplierId(),
                supplier == null ? null : supplier.getSupplierCode(), supplier == null ? null : supplier.getBusinessName(),
                po.getRequisitionId(), reqNumber, po.getOrderDate(), po.getExpectedDeliveryDate(), po.getCurrencyCode(),
                po.getStatus(), po.getSubtotal(), po.getTaxRatePercent(), po.getTaxAmount(), po.getTotalAmount(),
                po.getAmendmentCount(), po.getNotes(), po.getSourceReference(), po.getSupplierInvoiceReference(),
                po.getCreatedBy(), username(po.getCreatedBy()), po.getApprovedBy(), username(po.getApprovedBy()), po.getApprovedAt(),
                po.getIssuedBy(), username(po.getIssuedBy()), po.getIssuedAt(),
                po.getClosedBy(), username(po.getClosedBy()), po.getClosedAt(), po.getCloseReason(),
                po.getCancelledBy(), username(po.getCancelledBy()), po.getCancelledAt(), po.getCancelReason(),
                po.getCreatedAt(), po.getUpdatedAt(), lineResponses);
    }

    private void ensureNotSelf(Long createdBy) {
        if (Objects.equals(createdBy, actorId())) {
            throw new ForbiddenException("You cannot approve or reject your own purchase order");
        }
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
    private String trim(String v) { return v == null || v.isBlank() ? null : v.trim(); }
}
