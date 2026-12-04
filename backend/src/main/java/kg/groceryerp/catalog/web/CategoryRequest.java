package kg.groceryerp.catalog.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /categories}: подкатегория — с {@code parentId} корневой категории (FR-031). */
public record CategoryRequest(Long parentId, @NotBlank @Size(max = 80) String name) {
}
