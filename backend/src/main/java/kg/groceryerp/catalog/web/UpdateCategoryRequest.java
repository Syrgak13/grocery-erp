package kg.groceryerp.catalog.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code PUT /categories/{id}}: имя и родитель, с версией для оптимистической блокировки (API.md §1.4). */
public record UpdateCategoryRequest(Long parentId, @NotBlank @Size(max = 80) String name, @NotNull @Min(0) Long version) {
}
