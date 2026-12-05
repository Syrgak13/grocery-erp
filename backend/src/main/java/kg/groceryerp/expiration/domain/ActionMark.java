package kg.groceryerp.expiration.domain;

import java.time.Instant;

/** Отметка выполненного действия центра действий (FR-143). */
public record ActionMark(long id, long batchId, ExpiryAction action, RiskLevel levelAtAction, String linkedDocType,
                         Long linkedDocId, String comment, long doneBy, Instant doneAt) {
}
