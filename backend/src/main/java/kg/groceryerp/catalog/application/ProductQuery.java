package kg.groceryerp.catalog.application;

import kg.groceryerp.catalog.domain.ProductSortField;

/** Параметры списка товаров после разбора запроса (API.md §1.1, §5.3). */
public record ProductQuery(String q, Long categoryId, Boolean active, Boolean trackExpiry, boolean lowStock,
                           ProductSortField sort,
                           boolean ascending, int page, int size) {
}
