package kg.groceryerp.inventory.domain;

/** Типы движений запасов (FR-071, ALGORITHMS §4.1); знак количества проверяет и CHECK в БД. */
public enum MovementType {
    RECEIPT, RECEIPT_REVERSAL, SALE, CUSTOMER_RETURN, WRITE_OFF, WRITE_OFF_REVERSAL, ADJUSTMENT_PLUS, ADJUSTMENT_MINUS
}
