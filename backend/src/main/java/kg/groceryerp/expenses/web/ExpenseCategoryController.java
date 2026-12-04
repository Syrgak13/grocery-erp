package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import kg.groceryerp.expenses.application.ExpenseCategoryService;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Категории расходов (API.md §5.11, FR-162): только OWNER. */
@RestController
@RequestMapping("/api/v1/expense-categories")
@Tag(name = "Расходы")
class ExpenseCategoryController {

    private final ExpenseCategoryService categories;

    ExpenseCategoryController(ExpenseCategoryService categories) {
        this.categories = categories;
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Категории: стандартные, затем свои (включая архивные)")
    List<ExpenseCategoryView> list(CurrentUser user) {
        return categories.list(user).stream().map(ExpenseCategoryView::of).toList();
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Своя категория (AC-EXPN-05); название уникально без учёта регистра")
    ResponseEntity<ExpenseCategoryView> create(CurrentUser user, @RequestBody ExpenseCategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ExpenseCategoryView.of(categories.create(user, request.name())));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Переименовать или вернуть из архива свою категорию; стандартную — EXPENSE_CATEGORY_SYSTEM")
    ExpenseCategoryView update(CurrentUser user, @PathVariable long id, @RequestBody ExpenseCategoryRequest request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        return ExpenseCategoryView.of(categories.update(user, id, request.name(), request.active(), request.version()));
    }

    @DeleteMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Убрать свою категорию в архив; стандартную нельзя (EXPENSE_CATEGORY_SYSTEM)")
    ExpenseCategoryView archive(CurrentUser user, @PathVariable long id) {
        return ExpenseCategoryView.of(categories.archive(user, id));
    }
}
