package kg.groceryerp.inventory.domain;

/** Вид документа списания: обычное, массовое истёкших (BR-106), из возврата (Sprint 5), сторно (BR-104). */
public enum WriteOffKind {
    REGULAR, BULK_EXPIRED, RETURN_DAMAGED, REVERSAL
}
