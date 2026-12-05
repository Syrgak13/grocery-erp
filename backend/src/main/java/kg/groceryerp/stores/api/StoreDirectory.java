package kg.groceryerp.stores.api;

/**
 * Что модуль stores даёт другим модулям (ARCHITECTURE §4.3: только через пакет {@code api}).
 */
public interface StoreDirectory {

    /** Создать магазин с валютой KGS, часовым поясом Asia/Bishkek и настройками по умолчанию (FR-009, FR-012). */
    long createStore(String name, String address);

    /**
     * Заблокировать строку магазина до конца транзакции ({@code SELECT ... FOR UPDATE}).
     * Так сериализуются проверки «не больше 10 активных» (FR-016) и «есть активный OWNER» (FR-018).
     */
    void lockStore(long storeId);

    /** Название магазина для профиля пользователя. */
    String storeName(long storeId);

    /** Правила кассы магазина (FR-011): продажа в день срока (BR-020) и лимит ручной скидки STAFF (BR-081). */
    record SaleRules(boolean blockOnExpiryDay, java.math.BigDecimal staffDiscountLimitPct) {
    }

    SaleRules saleRules(long storeId);

    /** Правила возврата (FR-115): окно в днях от дня продажи (BR-092) и продажа в день срока (BR-020). */
    record ReturnRules(int windowDays, boolean blockOnExpiryDay) {
    }

    ReturnRules returnRules(long storeId);

    /**
     * Правила оценки сроков (BR-160, BR-161, BR-165): пороги уровней T1 ≤ T2 ≤ T3 в днях, окно средних продаж
     * в днях и продажа в день срока (BR-020).
     */
    record ExpiryRules(int t1Days, int t2Days, int t3Days, int riskWindowDays, boolean blockOnExpiryDay) {
    }

    ExpiryRules expiryRules(long storeId);

    /**
     * Значения пополнения по умолчанию (BR-130, BR-133, BR-152): срок поставки, цикл заказа, страховой запас,
     * окно средних продаж и через сколько дней просроченный заказ перестаёт учитываться.
     */
    record ReplenishmentRules(int leadTimeDays, int orderCycleDays, int safetyDays, int windowDays,
                              int overdueOrderIgnoreDays) {
    }

    ReplenishmentRules replenishmentRules(long storeId);

    /** Действующие магазины — для фоновых задач без пользователя (ночная сверка, FR-075). */
    java.util.List<Long> activeStoreIds();
}
