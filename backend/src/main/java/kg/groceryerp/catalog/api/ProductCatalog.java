package kg.groceryerp.catalog.api;

import java.util.Collection;
import java.util.Map;

/**
 * Каталог для других модулей (ARCHITECTURE §4.2). Склад отмечает первое движение товара,
 * после чего единицу измерения изменить нельзя (FR-030). Приёмка берёт снимок товара для строки.
 */
public interface ProductCatalog {

    void markHasMovements(long storeId, long productId);

    /** Товары магазина по id (чужие и несуществующие просто отсутствуют в ответе). */
    Map<Long, ProductSnapshot> snapshots(long storeId, Collection<Long> productIds);
}
