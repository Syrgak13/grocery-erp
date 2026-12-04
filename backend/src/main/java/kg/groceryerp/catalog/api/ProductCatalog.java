package kg.groceryerp.catalog.api;

/**
 * Каталог для других модулей (ARCHITECTURE §4.2). Склад отмечает первое движение товара,
 * после чего единицу измерения изменить нельзя (FR-030).
 */
public interface ProductCatalog {

    void markHasMovements(long storeId, long productId);
}
