package kg.groceryerp.inventory.web;

/** {@code confirmChanged} — провести, хотя учёт части строк изменился после ввода факта (AC-ADJ-04). */
public record PostStockCountRequest(Boolean confirmChanged) {

    boolean confirmed() {
        return Boolean.TRUE.equals(confirmChanged);
    }
}
