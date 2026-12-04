package kg.groceryerp.inventory.domain;

/** Причины списания (BR-100). RETURN_DAMAGED создаёт только система при возврате (Sprint 5). */
public enum WriteOffReason {
    EXPIRED, DAMAGED, SPOILED, SHORTAGE, RETURN_TO_SUPPLIER, RETURN_DAMAGED, OTHER;

    /** BR-105: для OTHER и SHORTAGE нужен комментарий не короче 3 символов. */
    public boolean requiresComment() {
        return this == OTHER || this == SHORTAGE;
    }

    /** Причины, которые пользователь выбирает сам. */
    public boolean selectableByUser() {
        return this != RETURN_DAMAGED;
    }
}
