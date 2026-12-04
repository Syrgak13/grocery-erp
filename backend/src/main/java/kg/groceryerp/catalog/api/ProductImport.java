package kg.groceryerp.catalog.api;

import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.security.CurrentUser;

/**
 * Импорт товаров из файла (FR-027). Каталог проверяет и создаёт свои поля; начальные остатки проводит
 * склад. Всё или ничего: сначала {@link #check} по всем строкам, и только без ошибок — {@link #create}.
 */
public interface ProductImport {

    /** Строка файла как текст; {@code line} — номер строки в файле (заголовок — строка 1). */
    record Row(int line, String name, String category, String unit, String retailPrice, String trackExpiry,
               String shelfLifeDays, String barcode) {
    }

    record RowError(int line, String field, String code) {
    }

    /** Ошибки и разобранные единица и учёт сроков по номеру строки — нужны складу для начальных остатков. */
    record Checked(List<RowError> errors, Map<Integer, String> units, Map<Integer, Boolean> trackExpiry) {
    }

    Checked check(long storeId, List<Row> rows);

    /** Создаёт недостающие категории и товары; возвращает id товара по номеру строки. */
    Map<Integer, Long> create(CurrentUser user, List<Row> rows);
}
