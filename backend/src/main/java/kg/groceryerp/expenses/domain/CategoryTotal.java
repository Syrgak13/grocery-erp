package kg.groceryerp.expenses.domain;

import java.math.BigDecimal;

/** Сумма расходов одной категории за период (FR-164). */
public record CategoryTotal(long categoryId, BigDecimal amount) {
}
