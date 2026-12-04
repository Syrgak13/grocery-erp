package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import kg.groceryerp.catalog.application.CategoryService;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Категории товаров (API.md §5.3). */
@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Каталог")
class CategoryController {

    private final CategoryService categories;

    CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping
    @Authenticated
    @Operation(summary = "Активные категории (плоский список; дерево строит клиент по parentId)")
    List<CategoryView> list(CurrentUser user) {
        return categories.list(user).stream().map(CategoryView::of).toList();
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Создать категорию или подкатегорию (не глубже двух уровней)")
    ResponseEntity<CategoryView> create(CurrentUser user, @Valid @RequestBody CategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CategoryView.of(categories.create(user, request.parentId(), request.name())));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Переименовать или перенести категорию")
    CategoryView update(CurrentUser user, @PathVariable long id, @Valid @RequestBody UpdateCategoryRequest request) {
        return CategoryView.of(categories.update(user, id, request.parentId(), request.name(), request.version()));
    }

    @PostMapping("/{id}/archive")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Архивировать пустую категорию (FR-032)")
    ResponseEntity<Void> archive(CurrentUser user, @PathVariable long id) {
        categories.archive(user, id);
        return ResponseEntity.noContent().build();
    }
}
