package kg.groceryerp.sales.domain;

/** Способ оплаты (FR-094): фиксируется только способ, без интеграции с банком. Один способ на чек. */
public enum PaymentMethod {
    CASH, CARD, TRANSFER
}
