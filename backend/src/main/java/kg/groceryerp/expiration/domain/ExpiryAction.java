package kg.groceryerp.expiration.domain;

import java.util.List;

/** Действие центра действий (FR-142, BR-166). Действия только рекомендуются, ничего не делается само. */
public enum ExpiryAction {
    WRITE_OFF, MARKDOWN, MOVE_FRONT, RETURN_TO_SUPPLIER;

    /**
     * Рекомендации по уровню, главная — первой (BR-166): EXPIRED — списать; CRITICAL — уценить и выложить вперёд,
     * при договорённости — вернуть поставщику; HIGH — выложить вперёд, рассмотреть уценку; MEDIUM — выложить
     * вперёд; LOW — ничего.
     */
    public static List<ExpiryAction> recommendedFor(RiskLevel level) {
        return switch (level) {
            case EXPIRED -> List.of(WRITE_OFF);
            case CRITICAL -> List.of(MARKDOWN, MOVE_FRONT, RETURN_TO_SUPPLIER);
            case HIGH -> List.of(MOVE_FRONT, MARKDOWN);
            case MEDIUM -> List.of(MOVE_FRONT);
            case LOW -> List.of();
        };
    }
}
