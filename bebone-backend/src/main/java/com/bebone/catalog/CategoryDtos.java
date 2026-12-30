package com.bebone.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CategoryDtos {
    private CategoryDtos() {}

    public record CreateCategoryRequest(
        @NotBlank @Size(max = 40) String code,
        @NotBlank @Size(max = 120) String name,
        Long parentId
    ) {}

    public record UpdateCategoryRequest(
        @NotBlank @Size(max = 120) String name,
        Long parentId
    ) {}

    public record CategoryResponse(
        Long id, String code, String name, Long parentId, boolean active
    ) {
        public static CategoryResponse from(Category c) {
            return new CategoryResponse(c.getId(), c.getCode(), c.getName(), c.getParentId(), c.isActive());
        }
    }
}
