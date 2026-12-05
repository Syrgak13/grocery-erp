package kg.groceryerp.expiration.domain;

/**
 * Группа списка сроков (FR-141, AC-EXP-01) — по дням до срока, без учёта продаж: истёкшие, истекают сегодня,
 * до порогов T1, T2, T3. Партия дальше T3 ни в одну группу не входит.
 */
public enum ExpiryGroup {
    EXPIRED, TODAY, CRITICAL, HIGH, MEDIUM;

    public static ExpiryGroup of(int daysLeft, int sellDays, RiskRules rules) {
        if (sellDays <= 0) {
            return EXPIRED;
        }
        if (daysLeft == 0) {
            return TODAY;
        }
        if (daysLeft <= rules.t1Days()) {
            return CRITICAL;
        }
        if (daysLeft <= rules.t2Days()) {
            return HIGH;
        }
        if (daysLeft <= rules.t3Days()) {
            return MEDIUM;
        }
        return null;
    }
}
