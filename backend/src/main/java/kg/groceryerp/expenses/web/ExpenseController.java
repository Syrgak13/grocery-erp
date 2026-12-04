package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import kg.groceryerp.expenses.application.ExpenseService;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Расходы (API.md §5.11): только OWNER (FR-165, AC-EXPN-04). */
@RestController
@RequestMapping("/api/v1/expenses")
@Tag(name = "Расходы")
class ExpenseController {

    private final ExpenseService expenses;

    ExpenseController(ExpenseService expenses) {
        this.expenses = expenses;
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Расходы за период (по умолчанию — текущий месяц) и итоги по категориям (FR-164)")
    ExpenseListResponse list(CurrentUser user,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) Long categoryId,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var listing = expenses.list(user, from, to, categoryId, page, size);
        var result = listing.page();
        return new ExpenseListResponse(listing.period().from(), listing.period().to(),
                result.getContent().stream().map(e -> ExpenseView.of(e, listing.categoryNames())).toList(),
                page, size, result.getTotalElements(), result.getTotalPages(), ExpenseView.text(listing.total()),
                listing.totals().stream()
                        .map(t -> new ExpenseListResponse.CategoryTotalView(t.categoryId(), t.name(), ExpenseView.text(t.amount())))
                        .toList());
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Записать расход (FR-161): сумма > 0 и ≤ 10 000 000,00")
    ResponseEntity<ExpenseView> create(CurrentUser user, @RequestBody ExpenseRequest request) {
        var expense = expenses.create(user, request.input());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ExpenseView.of(expense, expenses.categoryNames(user.storeId())));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить расход; нужна version, в аудит — старое и новое значение (FR-163)")
    ExpenseView update(CurrentUser user, @PathVariable long id, @RequestBody ExpenseRequest request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        var expense = expenses.update(user, id, request.input(), request.version());
        return ExpenseView.of(expense, expenses.categoryNames(user.storeId()));
    }

    @DeleteMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Удалить расход: мягкое удаление с записью в аудит (FR-163)")
    ResponseEntity<Void> delete(CurrentUser user, @PathVariable long id) {
        expenses.delete(user, id);
        return ResponseEntity.noContent().build();
    }
}
