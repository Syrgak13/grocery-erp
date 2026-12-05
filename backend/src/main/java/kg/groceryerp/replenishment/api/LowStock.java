package kg.groceryerp.replenishment.api;

import java.math.BigDecimal;
import java.util.List;

/**
 * Товары с малым остатком для панели STAFF (FR-173): доступно ≤ точки заказа (BR-171, AC-INV-07). Без денег и без
 * рекомендаций к заказу — закупочные решения остаются у OWNER (ROLE_PERMISSIONS M20).
 */
public interface LowStock {

    /** {@code stock} — годный остаток; {@code urgent} — флаг URGENT расчёта пополнения (есть спрос). */
    record Item(long productId, String name, String unit, BigDecimal stock, boolean urgent) {
    }

    /** Все такие товары: срочные сверху, затем по названию. */
    List<Item> lowStock(long storeId);
}
