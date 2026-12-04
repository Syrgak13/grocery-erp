package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.media.Schema;
import kg.groceryerp.expenses.domain.ExpenseCategory;

/** Категория расходов: {@code system} — стандартная, её не изменить и не удалить (AC-EXPN-05). */
@Schema(name = "ExpenseCategoryView")
public record ExpenseCategoryView(long id, String name, boolean system, boolean active, long version) {

    static ExpenseCategoryView of(ExpenseCategory category) {
        return new ExpenseCategoryView(category.getId(), category.getName(), category.isSystem(), category.isActive(),
                category.getVersion());
    }
}
