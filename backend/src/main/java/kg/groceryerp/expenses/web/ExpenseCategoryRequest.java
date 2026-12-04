package kg.groceryerp.expenses.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /expense-categories} — {@code name}; {@code PUT} — {@code name} и/или {@code active} и {@code version}. */
@Schema(name = "ExpenseCategoryRequest")
public record ExpenseCategoryRequest(String name, Boolean active, Long version) {
}
