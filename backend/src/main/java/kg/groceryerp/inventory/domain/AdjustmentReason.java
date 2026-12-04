package kg.groceryerp.inventory.domain;

/** Причина расхождения при инвентаризации и корректировке (FR-083). */
public enum AdjustmentReason {
    RECOUNT, SHORTAGE, SURPLUS, INPUT_ERROR, OTHER;

    /** AC-ADJ-02: для OTHER нужен комментарий. */
    public boolean requiresComment() {
        return this == OTHER;
    }
}
