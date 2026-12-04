package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import kg.groceryerp.expenses.application.ExpenseService;
import kg.groceryerp.expenses.domain.ExpensePaymentMethod;

/** {@code POST /expenses} и {@code PUT /expenses/{id}} (API.md §5.11); для изменения обязательна {@code version}. */
@Schema(name = "ExpenseRequest")
public record ExpenseRequest(LocalDate expenseDate, Long categoryId,
                             @Schema(type = "string", example = "5000.00") String amount,
                             ExpensePaymentMethod paymentMethod, String comment, Long version) {

    ExpenseService.Input input() {
        return new ExpenseService.Input(expenseDate, categoryId, amount, paymentMethod, comment);
    }
}
