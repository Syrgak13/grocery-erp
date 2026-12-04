package kg.groceryerp.inventory.web;

/** Итог импорта (FR-027); при {@code dryRun} ничего не создано. */
public record ImportResultView(int rows, int products, int openingBalances, Long importNumber, boolean dryRun) {
}
