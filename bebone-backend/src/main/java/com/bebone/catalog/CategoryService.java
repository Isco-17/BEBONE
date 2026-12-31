package com.bebone.catalog;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@Transactional
public class CategoryService {
    private final CategoryRepository categories;
    private final ProductRepository products;
    private final AuditService auditService;

    public CategoryService(CategoryRepository categories, ProductRepository products, AuditService auditService) {
        this.categories = categories;
        this.products = products;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public PageResponse<CategoryDtos.CategoryResponse> list(String q, Boolean active, Pageable pageable) {
        org.springframework.data.jpa.domain.Specification<Category> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("code")), pattern),
                        cb.like(cb.lower(root.get("name")), pattern)));
            }
            if (active != null) predicates.add(cb.equal(root.get("active"), active));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<Category> page = categories.findAll(spec, pageable);
        return PageResponse.of(page.map(CategoryDtos.CategoryResponse::from));
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public CategoryDtos.CategoryResponse get(Long id) {
        return CategoryDtos.CategoryResponse.from(require(id));
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public CategoryDtos.CategoryResponse create(CategoryDtos.CreateCategoryRequest request) {
        String code = request.code().trim().toUpperCase();
        if (categories.existsByCodeIgnoreCase(code)) throw new ConflictException("Category code already exists");
        if (request.parentId() != null) require(request.parentId());
        Category saved = categories.save(new Category(code, request.name().trim(), request.parentId()));
        auditService.record("CATEGORY_CREATED", "CATEGORY", String.valueOf(saved.getId()),
                "Category created", Map.of("code", code));
        return CategoryDtos.CategoryResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public CategoryDtos.CategoryResponse update(Long id, CategoryDtos.UpdateCategoryRequest request) {
        Category category = require(id);
        if (request.parentId() != null) {
            if (request.parentId().equals(id)) throw new IllegalArgumentException("Category cannot be its own parent");
            require(request.parentId());
            assertNoCategoryCycle(id, request.parentId());
        }
        category.update(request.name().trim(), request.parentId());
        auditService.record("CATEGORY_UPDATED", "CATEGORY", String.valueOf(id),
                "Category updated", Map.of("code", category.getCode()));
        return CategoryDtos.CategoryResponse.from(category);
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public CategoryDtos.CategoryResponse activate(Long id) {
        Category category = require(id);
        category.setActive(true);
        auditService.record("CATEGORY_ACTIVATED", "CATEGORY", String.valueOf(id),
                "Category activated", Map.of("code", category.getCode()));
        return CategoryDtos.CategoryResponse.from(category);
    }

    private void assertNoCategoryCycle(Long id, Long parentId) {
        java.util.Set<Long> visited = new java.util.HashSet<>();
        Long current = parentId;
        while (current != null && visited.add(current)) {
            if (current.equals(id)) throw new ConflictException("Category hierarchy cycle detected");
            current = categories.findById(current).map(Category::getParentId).orElse(null);
        }
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public CategoryDtos.CategoryResponse deactivate(Long id) {
        Category category = require(id);
        if (products.existsByCategory_Id(id)) {
            throw new ConflictException("Category is referenced by products and cannot be deactivated");
        }
        if (categories.existsByParentId(id)) {
            throw new ConflictException("Category has child categories and cannot be deactivated");
        }
        category.setActive(false);
        auditService.record("CATEGORY_DEACTIVATED", "CATEGORY", String.valueOf(id),
                "Category deactivated", Map.of("code", category.getCode()));
        return CategoryDtos.CategoryResponse.from(category);
    }

    private Category require(Long id) {
        return categories.findById(id).orElseThrow(() -> new NotFoundException("Category not found"));
    }
}
