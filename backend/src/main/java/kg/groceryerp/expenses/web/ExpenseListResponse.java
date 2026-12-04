package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** Список расходов за период и итоги по категориям по всему фильтру (FR-164). */
@Schema(name = "ExpenseListResponse")
public record ExpenseListResponse(LocalDate from, LocalDate to, List<ExpenseView> items, int page, int size,
                                  long totalItems, int totalPages,
                                  @Schema(type = "string", example = "8000.00") String total,
                                  List<CategoryTotalView> byCategory) {

    @Schema(name = "ExpenseCategoryTotal")
    public record CategoryTotalView(long categoryId, String name,
                                    @Schema(type = "string", example = "5000.00") String amount) {
    }
}
