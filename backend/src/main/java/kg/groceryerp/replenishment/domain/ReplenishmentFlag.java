package kg.groceryerp.replenishment.domain;

/**
 * Пометки рекомендации (BR-171, BR-175, BR-176, D-039): срочно, мало данных, ограничено сроком годности,
 * минимальный заказ больше, чем успеет продаться.
 */
public enum ReplenishmentFlag {
    URGENT, LOW_DATA, CAPPED_BY_SHELF_LIFE, MIN_ORDER_EXCEEDS_SHELF_LIFE
}
