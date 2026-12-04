package kg.groceryerp.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/** Проверки строки списания (BR-101–BR-105). Чистые функции, без базы. */
public final class WriteOffRules {

    public static final int MIN_COMMENT = 3;
    public static final int MAX_COMMENT = 500;

    private WriteOffRules() {
    }

    /** Причина: обязательна и выбирается пользователем; комментарий — по BR-105. Возвращает очищенный комментарий. */
    public static String requireReasonAndComment(WriteOffReason reason, String comment, String fieldPrefix) {
        if (reason == null) {
            throw BusinessException.forField(ErrorCode.REASON_REQUIRED, fieldPrefix + "reason");
        }
        if (!reason.selectableByUser()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, fieldPrefix + "reason");
        }
        return comment(reason.requiresComment(), comment, fieldPrefix);
    }

    /** Комментарий: обрезка пробелов, пусто — null, длина ≤ 500; обязательный — не короче 3 символов. */
    public static String comment(boolean required, String comment, String fieldPrefix) {
        String trimmed = comment == null || comment.isBlank() ? null : comment.strip();
        if (required && (trimmed == null || trimmed.length() < MIN_COMMENT)) {
            throw BusinessException.forField(ErrorCode.COMMENT_REQUIRED, fieldPrefix + "comment",
                    Map.of("min", MIN_COMMENT));
        }
        if (trimmed != null && trimmed.length() > MAX_COMMENT) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, fieldPrefix + "comment",
                    Map.of("max", MAX_COMMENT));
        }
        return trimmed;
    }

    /** BR-103: причина EXPIRED — только для истёкшей партии. */
    public static void requireExpiredForReason(WriteOffReason reason, Batch batch, LocalDate today, String fieldPrefix) {
        if (reason == WriteOffReason.EXPIRED && !batch.isExpiredOn(today)) {
            throw BusinessException.forField(ErrorCode.REASON_EXPIRED_NOT_EXPIRED, fieldPrefix + "reason");
        }
    }

    /** BR-101: количество не больше остатка партии (AC-WO-01). */
    public static void requireAvailable(BigDecimal quantity, BigDecimal onHand, String fieldPrefix) {
        if (quantity.compareTo(onHand) > 0) {
            throw BusinessException.forField(ErrorCode.STOCK_INSUFFICIENT, fieldPrefix + "quantity",
                    Map.of("available", onHand.setScale(3).toPlainString()));
        }
    }
}
