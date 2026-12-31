package com.bebone.catalog;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories", description = "Product category master data")
public class CategoryController {
    private final CategoryService service;

    public CategoryController(CategoryService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Search categories (permission: catalog:read)")
    public PageResponse<CategoryDtos.CategoryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "code", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(q, active, pageable);
    }

    @GetMapping("/{id}")
    public CategoryDtos.CategoryResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDtos.CategoryResponse create(@Valid @RequestBody CategoryDtos.CreateCategoryRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public CategoryDtos.CategoryResponse update(@PathVariable Long id,
            @Valid @RequestBody CategoryDtos.UpdateCategoryRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public CategoryDtos.CategoryResponse deactivate(@PathVariable Long id) { return service.deactivate(id); }

    @PostMapping("/{id}/activate")
    public CategoryDtos.CategoryResponse activate(@PathVariable Long id) { return service.activate(id); }
}
