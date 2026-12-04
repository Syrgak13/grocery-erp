package kg.groceryerp.inventory.web;

/** Подтверждение массового списания: сколько партий видел пользователь в предпросмотре (BR-106). */
public record BulkExpiredRequest(Integer expectedBatchCount) {
}
