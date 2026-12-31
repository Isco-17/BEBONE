package com.bebone.catalog;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.inventory.StockMovement;
import com.bebone.inventory.StockMovementRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@Transactional
public class ProductService {
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final UnitOfMeasureRepository units;
    private final AuditService auditService;
    private final StockMovementRepository movements;

    public ProductService(ProductRepository products, CategoryRepository categories,
                          UnitOfMeasureRepository units, AuditService auditService,
                          StockMovementRepository movements) {
        this.products = products;
        this.categories = categories;
        this.units = units;
        this.auditService = auditService;
        this.movements = movements;
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(String q, Long categoryId, Boolean active, Pageable pageable) {
        return list(q, categoryId, active, null, pageable);
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(String q, Long categoryId, Boolean active,
                                              Product.TrackingPolicy trackingPolicy, Pageable pageable) {
        org.springframework.data.jpa.domain.Specification<Product> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("sku")), pattern)));
            }
            if (categoryId != null) predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            if (active != null) predicates.add(cb.equal(root.get("active"), active));
            if (trackingPolicy != null) predicates.add(cb.equal(root.get("trackingPolicy"), trackingPolicy));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Product> page = products.findAll(spec, pageable);
        return PageResponse.of(page.map(ProductResponse::from));
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        return ProductResponse.from(require(id));
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public ProductResponse create(ProductRequest request) {
        String sku = request.sku().trim().toUpperCase();
        if (products.existsBySkuIgnoreCase(sku)) throw new ConflictException("SKU already exists");
        Category category = requireActiveCategory(request.categoryId());
        UnitOfMeasure unit = requireActiveUnit(request.baseUomId());
        Product saved = products.save(new Product(sku, request.name().trim(), request.description(),
                category, unit, request.trackingPolicy(), request.lowStockThreshold()));
        auditService.record("PRODUCT_CREATED", "PRODUCT", String.valueOf(saved.getId()),
                "Product created", Map.of("sku", sku, "name", saved.getName()));
        return ProductResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = require(id);
        String sku = request.sku().trim().toUpperCase();
        if (!product.getSku().equalsIgnoreCase(sku) && products.existsBySkuIgnoreCase(sku)) {
            throw new ConflictException("SKU already exists");
        }
        Category category = requireActiveCategory(request.categoryId());
        UnitOfMeasure unit = requireActiveUnit(request.baseUomId());
        product.update(request.name().trim(), request.description(), category, unit,
                request.trackingPolicy(), request.lowStockThreshold());
        auditService.record("PRODUCT_UPDATED", "PRODUCT", String.valueOf(id),
                "Product updated", Map.of("sku", product.getSku(), "name", product.getName()));
        return ProductResponse.from(product);
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public ProductResponse deactivate(Long id) {
        Product product = require(id);
        if (movements.existsByProductIdAndStatus(id, StockMovement.Status.POSTED)) {
            throw new ConflictException("Product with posted stock movements cannot be deactivated");
        }
        product.setActive(false);
        auditService.record("PRODUCT_DEACTIVATED", "PRODUCT", String.valueOf(id),
                "Product marked inactive", Map.of("sku", product.getSku()));
        return ProductResponse.from(product);
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public ProductResponse activate(Long id) {
        Product product = require(id);
        product.setActive(true);
        auditService.record("PRODUCT_ACTIVATED", "PRODUCT", String.valueOf(id),
                "Product activated", Map.of("sku", product.getSku()));
        return ProductResponse.from(product);
    }

    public void assertActiveForNewTransaction(Long productId) {
        if (!require(productId).isActive()) {
            throw new ConflictException("Inactive product cannot be used for new transactions");
        }
    }

    private UnitOfMeasure requireActiveUnit(Long id) {
        UnitOfMeasure unit = units.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Unit of measure not found"));
        if (!unit.isActive()) throw new IllegalArgumentException("Unit of measure is inactive");
        return unit;
    }

    private Category requireActiveCategory(Long id) {
        Category category = categories.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        if (!category.isActive()) throw new IllegalArgumentException("Category is inactive");
        return category;
    }

    private Product require(Long id) {
        return products.findById(id).orElseThrow(() -> new NotFoundException("Product not found"));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
