package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expenses.application.ExpenseService;
import kg.groceryerp.expenses.application.RecurringExpenseService;
import kg.groceryerp.expenses.domain.ExpensePaymentMethod;
import kg.groceryerp.expenses.domain.RecurringExpense;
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

/** Шаблоны повторяющихся расходов (FR-166, API.md §5.11): только OWNER. */
@RestController
@RequestMapping("/api/v1/recurring-expenses")
@Tag(name = "Расходы")
class RecurringExpenseController {

    private final RecurringExpenseService templates;
    private final ExpenseService expenses;

    RecurringExpenseController(RecurringExpenseService templates, ExpenseService expenses) {
        this.templates = templates;
        this.expenses = expenses;
    }

    @Schema(name = "RecurringExpenseRequest")
    record Request(Long categoryId, @Schema(type = "string", example = "20000.00") String amount,
                   ExpensePaymentMethod paymentMethod, Integer dayOfMonth, String comment, Boolean active,
                   Long version) {

        RecurringExpenseService.Input input() {
            return new RecurringExpenseService.Input(categoryId, amount, paymentMethod, dayOfMonth, comment, active);
        }
    }

    @Schema(name = "RecurringExpenseView")
    record View(long id, long categoryId, String categoryName,
                @Schema(type = "string", example = "20000.00") String amount, ExpensePaymentMethod paymentMethod,
                int dayOfMonth, String comment, boolean active, LocalDate lastGeneratedFor, long version) {

        static View of(RecurringExpense t, Map<Long, String> names) {
            return new View(t.getId(), t.getCategoryId(), names.getOrDefault(t.getCategoryId(), ""),
                    ExpenseView.text(t.getAmount()), t.getPaymentMethod(), t.getDayOfMonth(), t.getComment(),
                    t.isActive(), t.getLastGeneratedFor(), t.getVersion());
        }
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Шаблоны: действующие сверху")
    List<View> list(CurrentUser user) {
        var names = expenses.categoryNames(user.storeId());
        return templates.list(user).stream().map(t -> View.of(t, names)).toList();
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Новый шаблон; день месяца 1–28. Если день уже прошёл — первый расход в следующем месяце")
    ResponseEntity<View> create(CurrentUser user, @RequestBody Request request) {
        var saved = templates.create(user, request.input());
        return ResponseEntity.status(HttpStatus.CREATED).body(View.of(saved, expenses.categoryNames(user.storeId())));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить шаблон; нужна version. Созданные расходы не меняются")
    View update(CurrentUser user, @PathVariable long id, @RequestBody Request request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        var saved = templates.update(user, id, request.input(), request.version());
        return View.of(saved, expenses.categoryNames(user.storeId()));
    }

    @DeleteMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Выключить шаблон (созданные расходы остаются); 204")
    ResponseEntity<Void> delete(CurrentUser user, @PathVariable long id) {
        templates.deactivate(user, id);
        return ResponseEntity.noContent().build();
    }
}
