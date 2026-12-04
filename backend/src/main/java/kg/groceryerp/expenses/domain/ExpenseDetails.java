package kg.groceryerp.expenses.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Поля расхода из запроса, уже разобранные: сумма с 2 знаками, комментарий обрезан. */
public record ExpenseDetails(LocalDate expenseDate, long categoryId, BigDecimal amount,
                             ExpensePaymentMethod paymentMethod, String comment) {
}
