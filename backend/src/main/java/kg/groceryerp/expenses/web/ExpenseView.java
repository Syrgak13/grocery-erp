package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import kg.groceryerp.expenses.domain.Expense;
import kg.groceryerp.expenses.domain.ExpensePaymentMethod;

/** Расход для OWNER (FR-161). */
@Schema(name = "ExpenseView")
public record ExpenseView(long id, LocalDate expenseDate, long categoryId, String categoryName,
                          @Schema(type = "string", example = "5000.00") String amount,
                          ExpensePaymentMethod paymentMethod, String comment, Long recurringExpenseId,
                          long version) {

    static ExpenseView of(Expense expense, Map<Long, String> categoryNames) {
        return new ExpenseView(expense.getId(), expense.getExpenseDate(), expense.getCategoryId(),
                categoryNames.getOrDefault(expense.getCategoryId(), ""), text(expense.getAmount()),
                expense.getPaymentMethod(), expense.getComment(), expense.getRecurringExpenseId(),
                expense.getVersion());
    }

    static String text(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
