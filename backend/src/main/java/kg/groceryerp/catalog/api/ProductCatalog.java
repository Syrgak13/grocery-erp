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

    /**
     * Товар для пополнения (FR-028, BR-170–BR-176): параметры заказа и срок годности. {@code null} в параметре —
     * значение по умолчанию магазина или правила §11.4.
     */
    record ReplenishmentProduct(long id, int code, String name, String unit, Long categoryId, boolean active,
                                boolean trackExpiry, Integer shelfLifeDays, Long preferredSupplierId,
                                Integer safetyDays, java.math.BigDecimal orderMultiple,
                                java.math.BigDecimal minOrderQty) {
    }

    /** Действующие товары магазина. */
    java.util.List<ReplenishmentProduct> replenishmentProducts(long storeId);

    /** Товар магазина (в том числе архивный); чужой — пусто. */
    java.util.Optional<ReplenishmentProduct> replenishmentProduct(long storeId, long productId);

    /** Параметры пополнения, проверенные вызывающим; поставщик должен быть этого магазина. Пишется в аудит. */
    record ReplenishmentParams(Long preferredSupplierId, Integer safetyDays, java.math.BigDecimal orderMultiple,
                               java.math.BigDecimal minOrderQty) {
    }

    void updateReplenishment(long storeId, long userId, long productId, ReplenishmentParams params);

    /** Запомнить предпочтительного поставщика, если он ещё не задан (заказ из группы «Без поставщика»). */
    void setPreferredSupplierIfMissing(long storeId, long userId, long productId, long supplierId);
}
