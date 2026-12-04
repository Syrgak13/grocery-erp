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

    /**
     * Активные товары для инвентаризации (FR-081): все или категории вместе с подкатегориями. Категория не
     * найдена — NOT_FOUND, архивная — CATEGORY_ARCHIVED у поля {@code categoryId}.
     */
    java.util.List<Long> activeProductIds(long storeId, Long categoryId);

    /** Категория товара для отчётов; {@code categoryId} и {@code name} — {@code null}, если категории нет. */
    record ProductCategory(Long categoryId, String name) {
    }

    /** Текущие категории всех товаров магазина (отчёт о продажах по категориям, FR-151). */
    Map<Long, ProductCategory> productCategories(long storeId);
}
