package kg.groceryerp.inventory.web;

/** Причина блокировки партии, до 200 символов (FR-063). */
public record BlockBatchRequest(String reason) {
}
