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

    /** Действующие магазины — для фоновых задач без пользователя (ночная сверка, FR-075). */
    java.util.List<Long> activeStoreIds();
}
