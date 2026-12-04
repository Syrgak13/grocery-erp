package kg.groceryerp.expenses.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Что модуль expenses даёт финансовым отчётам (ARCHITECTURE §4): итоги расходов за период. */
public interface ExpenseFigures {

    /** Итог одной категории; категории без расходов в период не попадают. */
    record CategoryAmount(long categoryId, String name, BigDecimal amount) {
    }

    /** Итоги по категориям за период включительно, по убыванию суммы; удалённые расходы не учитываются. */
    List<CategoryAmount> totalsByCategory(long storeId, LocalDate from, LocalDate to);
}
