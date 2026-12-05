package kg.groceryerp.purchases.domain;

/** Статусы заказа поставщику (FR-057). Ожидаемыми поставками считаются ORDERED и PARTIALLY_RECEIVED (BR-150). */
public enum PurchaseOrderStatus {
    DRAFT, ORDERED, PARTIALLY_RECEIVED, RECEIVED, CANCELLED;

    public boolean open() {
        return this == ORDERED || this == PARTIALLY_RECEIVED;
    }
}
