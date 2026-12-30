package com.bebone.procurement.requisition;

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
import com.bebone.procurement.common.ProcurementReference;
import com.bebone.security.BeboneUserDetails;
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
public class PurchaseRequisitionService {
    private final PurchaseRequisitionRepository requisitions;
    private final ProductRepository products;
    private final ProductService productService;
    private final UnitOfMeasureRepository units;
    private final ProcurementApprovalEventRepository approvalEvents;
    private final UserRepository users;
    private final AuditService auditService;

    public PurchaseRequisitionService(PurchaseRequisitionRepository requisitions, ProductRepository products,
                                      ProductService productService, UnitOfMeasureRepository units,
                                      ProcurementApprovalEventRepository approvalEvents, UserRepository users,
                                      AuditService auditService) {
        this.requisitions = requisitions; this.products = products; this.productService = productService;
        this.units = units; this.approvalEvents = approvalEvents; this.users = users; this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('procurement:request')")
    public PurchaseRequisitionDtos.RequisitionResponse create(PurchaseRequisitionDtos.CreateRequisitionRequest request) {
        PurchaseRequisition req = new PurchaseRequisition(ProcurementReference.generate("PR"), actorId(),
                trim(request.department()), request.requiredBy(), trim(request.justification()));
        applyLines(req, request.lines());
        PurchaseRequisition saved = requisitions.saveAndFlush(req);
        audit("PURCHASE_REQUISITION_CREATED", saved, "Purchase requisition created", Map.of("status", saved.getStatus().name()));
        return toResponse(saved);
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public PageResponse<PurchaseRequisitionDtos.RequisitionResponse> list(PurchaseRequisition.Status status, Pageable pageable) {
        Specification<PurchaseRequisition> spec = (root, q, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
        Page<PurchaseRequisition> page = requisitions.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('procurement:read')")
    @Transactional(readOnly = true)
    public PurchaseRequisitionDtos.RequisitionResponse get(Long id) { return toResponse(require(id)); }

    @PreAuthorize("@permissions.has('procurement:request')")
    public PurchaseRequisitionDtos.RequisitionResponse update(Long id, PurchaseRequisitionDtos.CreateRequisitionRequest request) {
        PurchaseRequisition req = requireOwnedEditable(id);
        req.update(trim(request.department()), request.requiredBy(), trim(request.justification()));
        req.clearLines();
        applyLines(req, request.lines());
        audit("PURCHASE_REQUISITION_UPDATED", req, "Purchase requisition updated", Map.of("status", req.getStatus().name()));
        return toResponse(req);
    }

    @PreAuthorize("@permissions.has('procurement:request')")
    public PurchaseRequisitionDtos.RequisitionResponse submit(Long id) {
        PurchaseRequisition req = requireOwnedEditable(id);
        if (req.getLines().isEmpty()) throw new ConflictException("Requisition must have at least one line");
        req.submit();
        recordApproval(req, "SUBMITTED", null);
        audit("PURCHASE_REQUISITION_SUBMITTED", req, "Purchase requisition submitted", Map.of());
        return toResponse(req);
    }

    @PreAuthorize("@permissions.has('procurement:approve')")
    public PurchaseRequisitionDtos.RequisitionResponse approve(Long id, PurchaseRequisitionDtos.DecisionRequest request) {
        PurchaseRequisition req = require(id);
        if (req.getStatus() != PurchaseRequisition.Status.SUBMITTED) throw new ConflictException("Only submitted requisitions can be approved");
        ensureNotSelf(req.getRequestedBy());
        req.approve(actorId(), trim(request == null ? null : request.comment()));
        recordApproval(req, "APPROVED", req.getDecisionComment());
        audit("PURCHASE_REQUISITION_APPROVED", req, "Purchase requisition approved", Map.of("comment", safe(req.getDecisionComment())));
        return toResponse(req);
    }

    @PreAuthorize("@permissions.has('procurement:approve')")
    public PurchaseRequisitionDtos.RequisitionResponse reject(Long id, PurchaseRequisitionDtos.DecisionRequest request) {
        PurchaseRequisition req = require(id);
        if (req.getStatus() != PurchaseRequisition.Status.SUBMITTED) throw new ConflictException("Only submitted requisitions can be rejected or returned");
        String comment = trim(request == null ? null : request.comment());
        if (comment == null) throw new IllegalArgumentException("A comment is required to reject or return a requisition");
        ensureNotSelf(req.getRequestedBy());
        req.reject(actorId(), comment);
        recordApproval(req, "REJECTED", comment);
        audit("PURCHASE_REQUISITION_REJECTED", req, "Purchase requisition rejected", Map.of("comment", comment));
        return toResponse(req);
    }

    @PreAuthorize("@permissions.has('procurement:approve')")
    public PurchaseRequisitionDtos.RequisitionResponse returnForCorrection(Long id, PurchaseRequisitionDtos.DecisionRequest request) {
        PurchaseRequisition req = require(id);
        if (req.getStatus() != PurchaseRequisition.Status.SUBMITTED) throw new ConflictException("Only submitted requisitions can be returned for correction");
        String comment = trim(request == null ? null : request.comment());
        if (comment == null) throw new IllegalArgumentException("A comment is required to return a requisition");
        ensureNotSelf(req.getRequestedBy());
        req.returnForCorrection(actorId(), comment);
        recordApproval(req, "RETURNED", comment);
        audit("PURCHASE_REQUISITION_RETURNED", req, "Purchase requisition returned for correction", Map.of("comment", comment));
        return toResponse(req);
    }

    @PreAuthorize("@permissions.has('procurement:request')")
    public PurchaseRequisitionDtos.RequisitionResponse cancel(Long id, PurchaseRequisitionDtos.DecisionRequest request) {
        PurchaseRequisition req = requireOwnedEditable(id);
        req.cancel();
        recordApproval(req, "CANCELLED", trim(request == null ? null : request.comment()));
        audit("PURCHASE_REQUISITION_CANCELLED", req, "Purchase requisition cancelled", Map.of());
        return toResponse(req);
    }

    public PurchaseRequisition requireApproved(Long id) {
        PurchaseRequisition req = require(id);
        if (req.getStatus() != PurchaseRequisition.Status.APPROVED) {
            throw new ConflictException("Purchase requisition must be approved before conversion to a PO");
        }
        return req;
    }

    public PurchaseRequisition require(Long id) {
        return requisitions.findById(id).orElseThrow(() -> new NotFoundException("Purchase requisition not found"));
    }

    private PurchaseRequisition requireOwnedEditable(Long id) {
        PurchaseRequisition req = require(id);
        if (!(req.getStatus() == PurchaseRequisition.Status.DRAFT || req.getStatus() == PurchaseRequisition.Status.RETURNED)) {
            throw new ConflictException("Only draft or returned requisitions can be edited");
        }
        Long actor = actorId();
        boolean admin = isAdmin();
        if (!admin && !Objects.equals(req.getRequestedBy(), actor)) {
            throw new ForbiddenException("You can only modify your own draft requisitions");
        }
        return req;
    }

    private void applyLines(PurchaseRequisition req, List<PurchaseRequisitionDtos.LineRequest> lines) {
        Set<Long> seen = new HashSet<>();
        for (PurchaseRequisitionDtos.LineRequest line : lines) {
            if (!seen.add(line.productId())) throw new IllegalArgumentException("Duplicate product in requisition lines: " + line.productId());
            if (line.quantity() == null || line.quantity().compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("quantity must be greater than zero");
            productService.assertActiveForNewTransaction(line.productId());
            Product product = products.findById(line.productId()).orElseThrow(() -> new NotFoundException("Product not found"));
            if (!Objects.equals(product.getBaseUomId(), line.baseUomId())) {
                throw new IllegalArgumentException("baseUomId must match the product base unit of measure");
            }
            units.findById(line.baseUomId()).orElseThrow(() -> new IllegalArgumentException("Unit of measure not found"));
            req.addLine(new PurchaseRequisitionLine(line.productId(), line.quantity(), line.baseUomId(), trim(line.notes())));
        }
    }

    private void recordApproval(PurchaseRequisition req, String action, String comment) {
        approvalEvents.save(new ProcurementApprovalEvent("PURCHASE_REQUISITION", req.getId(),
                req.getRequisitionNumber(), action, actorId(), actorUsername(), comment));
    }

    private void audit(String action, PurchaseRequisition req, String summary, Map<String, Object> details) {
        Map<String, Object> payload = new LinkedHashMap<>(details);
        payload.put("requisitionNumber", req.getRequisitionNumber());
        payload.put("requisitionId", req.getId());
        auditService.record(action, "PURCHASE_REQUISITION", String.valueOf(req.getId()), summary, payload);
    }

    public PurchaseRequisitionDtos.RequisitionResponse toResponse(PurchaseRequisition req) {
        List<PurchaseRequisitionDtos.LineResponse> lines = req.getLines().stream().map(line -> {
            Product p = products.findById(line.getProductId()).orElse(null);
            String uom = units.findById(line.getBaseUomId()).map(u -> u.getCode()).orElse(null);
            return new PurchaseRequisitionDtos.LineResponse(line.getId(), line.getProductId(),
                    p == null ? null : p.getSku(), p == null ? null : p.getName(),
                    line.getRequestedQuantity(), line.getBaseUomId(), uom, line.getNotes());
        }).toList();
        return new PurchaseRequisitionDtos.RequisitionResponse(req.getId(), req.getRequisitionNumber(),
                req.getRequestedBy(), username(req.getRequestedBy()), req.getDepartment(), req.getRequiredBy(),
                req.getJustification(), req.getStatus(), req.getSubmittedAt(), req.getApprovedBy(),
                username(req.getApprovedBy()), req.getApprovedAt(), req.getDecisionComment(),
                req.getConvertedPoId(), req.getCreatedAt(), req.getUpdatedAt(), lines);
    }

    private void ensureNotSelf(Long requestedBy) {
        if (Objects.equals(requestedBy, actorId()) && !isAdmin()) {
            throw new ForbiddenException("You cannot approve or reject your own requisition");
        }
    }

    private boolean isAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SYSTEM_ADMINISTRATOR"));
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
    private String safe(String v) { return v == null ? "" : v; }
}
