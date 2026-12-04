package kg.groceryerp.inventory.persistence;

/**
 * Партия без загрузки сущности. Документы читают партии до блокировки только так: загруженная сущность
 * осталась бы в контексте Hibernate, и блокирующий запрос вернул бы её устаревшее состояние.
 */
public record BatchRef(long id, long productId) {
}
