package kg.groceryerp.inventory.domain;

/** Списание проводится сразу; REVERSED — к нему создан сторнирующий документ. */
public enum WriteOffStatus {
    POSTED, REVERSED
}
