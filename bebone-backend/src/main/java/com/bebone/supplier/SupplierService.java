package com.bebone.supplier;

import com.bebone.audit.AuditService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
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
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class SupplierService {
    private final SupplierRepository suppliers;
    private final SupplierProductRepository supplierProducts;
    private final ProductRepository products;
    private final AuditService auditService;

    public SupplierService(SupplierRepository suppliers, SupplierProductRepository supplierProducts,
                           ProductRepository products, AuditService auditService) {
        this.suppliers = suppliers;
        this.supplierProducts = supplierProducts;
        this.products = products;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse create(SupplierDtos.CreateSupplierRequest request) {
        String code = request.supplierCode().trim().toUpperCase();
        String identifier = validateBusinessIdentifier(request.businessIdentifier(), null);
        if (suppliers.existsBySupplierCodeIgnoreCase(code)) throw new ConflictException("Supplier code already exists");
        Supplier saved = suppliers.save(new Supplier(code, request.businessName().trim(), identifier,
                trim(request.contactPerson()), trim(request.phone()), trim(request.email()),
                trim(request.address()), trim(request.notes()), actorId()));
        auditService.record("SUPPLIER_CREATED", "SUPPLIER", String.valueOf(saved.getId()),
                "Supplier created", Map.of("supplierCode", code, "businessName", saved.getBusinessName()));
        return toResponse(saved);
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
                        cb.like(cb.lower(cb.coalesce(root.get("businessIdentifier"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("contactPerson"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern)));
            }
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Supplier> page = suppliers.findAll(spec, pageable);
        return PageResponse.of(page.map(this::toResponse));
    }

    @PreAuthorize("@permissions.has('supplier:read')")
    @Transactional(readOnly = true)
    public SupplierDtos.SupplierResponse get(Long id) {
        return toResponse(require(id));
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse update(Long id, SupplierDtos.UpdateSupplierRequest request) {
        Supplier supplier = require(id);
        String identifier = validateBusinessIdentifier(request.businessIdentifier(), supplier.getId());
        supplier.update(request.businessName().trim(), identifier, trim(request.contactPerson()), trim(request.phone()),
                trim(request.email()), trim(request.address()), trim(request.notes()));
        auditService.record("SUPPLIER_UPDATED", "SUPPLIER", String.valueOf(id),
                "Supplier updated", Map.of("supplierCode", supplier.getSupplierCode()));
        return toResponse(supplier);
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.SupplierResponse setStatus(Long id, Supplier.Status status) {
        Supplier supplier = require(id);
        supplier.setStatus(status);
        auditService.record(status == Supplier.Status.ACTIVE ? "SUPPLIER_ACTIVATED" : "SUPPLIER_DEACTIVATED",
                "SUPPLIER", String.valueOf(id), "Supplier status changed",
                Map.of("supplierCode", supplier.getSupplierCode(), "status", status.name()));
        return toResponse(supplier);
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.LinkResponse createLink(Long supplierId, SupplierDtos.LinkRequest request) {
        Supplier supplier = require(supplierId);
        Product product = activeProduct(request.productId());
        if (supplierProducts.existsBySupplierIdAndProductId(supplierId, product.getId())) {
            throw new ConflictException("Supplier product link already exists");
        }
        String supplierProductCode = trim(request.supplierProductCode());
        if (supplierProductCode != null
                && supplierProducts.existsBySupplierIdAndSupplierProductCodeIgnoreCase(supplierId, supplierProductCode)) {
            throw new ConflictException("Supplier product code already exists for this supplier");
        }
        if (request.leadTimeDays() != null && request.leadTimeDays() < 0) {
            throw new IllegalArgumentException("leadTimeDays must not be negative");
        }
        SupplierProduct saved = supplierProducts.save(new SupplierProduct(supplierId, product.getId(),
                supplierProductCode, request.leadTimeDays(), request.preferredFlag(), trim(request.notes())));
        auditService.record("SUPPLIER_PRODUCT_LINKED", "SUPPLIER", String.valueOf(supplierId),
                "Supplier product link created", Map.of("supplierCode", supplier.getSupplierCode(), "sku", product.getSku()));
        return toLinkResponse(saved);
    }

    @PreAuthorize("@permissions.has('supplier:read')")
    @Transactional(readOnly = true)
    public List<SupplierDtos.LinkResponse> listLinks(Long supplierId) {
        require(supplierId);
        return supplierProducts.findBySupplierIdOrderByProductId(supplierId).stream()
                .map(this::toLinkResponse).toList();
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public SupplierDtos.LinkResponse updateLink(Long supplierId, Long productId, SupplierDtos.LinkRequest request) {
        Supplier supplier = require(supplierId);
        activeProduct(productId);
        if (!request.productId().equals(productId)) {
            throw new IllegalArgumentException("Product in payload must match the link being updated");
        }
        SupplierProduct link = supplierProducts.findBySupplierIdAndProductId(supplierId, productId)
                .orElseThrow(() -> new NotFoundException("Supplier product link not found"));
        String supplierProductCode = trim(request.supplierProductCode());
        if (supplierProductCode != null && supplierProducts.findAll().stream()
                .anyMatch(other -> !other.getId().equals(link.getId())
                        && other.getSupplierId().equals(supplierId)
                        && supplierProductCode.equalsIgnoreCase(other.getSupplierProductCode()))) {
            throw new ConflictException("Supplier product code already exists for this supplier");
        }
        if (request.leadTimeDays() != null && request.leadTimeDays() < 0) {
            throw new IllegalArgumentException("leadTimeDays must not be negative");
        }
        link.update(supplierProductCode, request.leadTimeDays(), request.preferredFlag(), trim(request.notes()));
        auditService.record("SUPPLIER_PRODUCT_LINK_UPDATED", "SUPPLIER", String.valueOf(supplierId),
                "Supplier product link updated", Map.of("supplierCode", supplier.getSupplierCode(), "productId", productId));
        return toLinkResponse(link);
    }

    @PreAuthorize("@permissions.has('supplier:manage')")
    public void deleteLink(Long supplierId, Long productId) {
        Supplier supplier = require(supplierId);
        SupplierProduct link = supplierProducts.findBySupplierIdAndProductId(supplierId, productId)
                .orElseThrow(() -> new NotFoundException("Supplier product link not found"));
        supplierProducts.delete(link);
        auditService.record("SUPPLIER_PRODUCT_LINK_REMOVED", "SUPPLIER", String.valueOf(supplierId),
                "Supplier product link removed", Map.of("supplierCode", supplier.getSupplierCode(), "productId", productId));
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

    private String validateBusinessIdentifier(String value, Long currentSupplierId) {
        String identifier = trim(value);
        if (identifier == null) return null;
        boolean exists = currentSupplierId == null
                ? suppliers.existsByBusinessIdentifierIgnoreCase(identifier)
                : suppliers.existsByBusinessIdentifierIgnoreCaseAndIdNot(identifier, currentSupplierId);
        if (exists) throw new ConflictException("Business/tax identifier already registered for another supplier");
        return identifier;
    }

    private Product activeProduct(Long productId) {
        Product product = products.findById(productId).orElseThrow(() -> new NotFoundException("Product not found"));
        if (!product.isActive()) throw new ConflictException("Product is inactive");
        return product;
    }

    private SupplierDtos.SupplierResponse toResponse(Supplier supplier) {
        return SupplierDtos.SupplierResponse.of(supplier,
                supplierProducts.findBySupplierIdOrderByProductId(supplier.getId()).stream()
                        .map(this::toLinkResponse).toList());
    }

    private SupplierDtos.LinkResponse toLinkResponse(SupplierProduct link) {
        Product product = products.findById(link.getProductId()).orElse(null);
        return new SupplierDtos.LinkResponse(link.getId(), link.getSupplierId(), link.getProductId(),
                product == null ? null : product.getSku(), product == null ? null : product.getName(),
                link.getSupplierProductCode(), link.getLeadTimeDays(), link.isPreferredFlag(),
                link.getNotes(), link.getCreatedAt(), link.getUpdatedAt());
    }

    private Long actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) return details.userId();
        return null;
    }

    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
