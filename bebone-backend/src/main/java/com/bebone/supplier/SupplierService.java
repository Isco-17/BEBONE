package com.bebone.supplier;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.security.BeboneUserDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Map;

@Service
@Transactional
public class SupplierService {
    private final SupplierRepository suppliers;
    private final AuditService auditService;

    public SupplierService(SupplierRepository suppliers, AuditService auditService) {
        this.suppliers = suppliers;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse create(SupplierDtos.CreateSupplierRequest request) {
        String code = request.supplierCode().trim().toUpperCase();
        if (suppliers.existsBySupplierCodeIgnoreCase(code)) throw new ConflictException("Supplier code already exists");
        Supplier saved = suppliers.save(new Supplier(code, request.businessName().trim(),
                trim(request.contactPerson()), trim(request.phone()), trim(request.email()),
                trim(request.address()), trim(request.notes()), actorId()));
        auditService.record("SUPPLIER_CREATED", "SUPPLIER", String.valueOf(saved.getId()),
                "Supplier created", Map.of("supplierCode", code, "businessName", saved.getBusinessName()));
        return SupplierDtos.SupplierResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('supplier:read')")
    @Transactional(readOnly = true)
    public PageResponse<SupplierDtos.SupplierResponse> list(String q, Supplier.Status status, Pageable pageable) {
        Specification<Supplier> spec = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("supplierCode")), pattern),
                        cb.like(cb.lower(root.get("businessName")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("contactPerson"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern)));
            }
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Supplier> page = suppliers.findAll(spec, pageable);
        return PageResponse.of(page.map(SupplierDtos.SupplierResponse::from));
    }

    @PreAuthorize("@permissions.has('supplier:read')")
    @Transactional(readOnly = true)
    public SupplierDtos.SupplierResponse get(Long id) {
        return SupplierDtos.SupplierResponse.from(require(id));
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse update(Long id, SupplierDtos.UpdateSupplierRequest request) {
        Supplier supplier = require(id);
        supplier.update(request.businessName().trim(), trim(request.contactPerson()), trim(request.phone()),
                trim(request.email()), trim(request.address()), trim(request.notes()));
        auditService.record("SUPPLIER_UPDATED", "SUPPLIER", String.valueOf(id),
                "Supplier updated", Map.of("supplierCode", supplier.getSupplierCode()));
        return SupplierDtos.SupplierResponse.from(supplier);
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse setStatus(Long id, Supplier.Status status) {
        Supplier supplier = require(id);
        supplier.setStatus(status);
        auditService.record(status == Supplier.Status.ACTIVE ? "SUPPLIER_ACTIVATED" : "SUPPLIER_DEACTIVATED",
                "SUPPLIER", String.valueOf(id), "Supplier status changed",
                Map.of("supplierCode", supplier.getSupplierCode(), "status", status.name()));
        return SupplierDtos.SupplierResponse.from(supplier);
    }

    public Supplier requireActive(Long id) {
        Supplier supplier = require(id);
        if (supplier.getStatus() != Supplier.Status.ACTIVE) {
            throw new ConflictException("Supplier is inactive and cannot be used for new purchase orders");
        }
        return supplier;
    }

    public Supplier require(Long id) {
        return suppliers.findById(id).orElseThrow(() -> new NotFoundException("Supplier not found"));
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        return null;
    }

    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
