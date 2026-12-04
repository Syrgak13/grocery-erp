package kg.groceryerp.inventory.domain;

/** Статус партии (ALGORITHMS §4.3). «Истёкшая» — не статус, а вычисляется по дате (BR-020). */
public enum BatchStatus {
    ACTIVE, BLOCKED, DEPLETED
}
