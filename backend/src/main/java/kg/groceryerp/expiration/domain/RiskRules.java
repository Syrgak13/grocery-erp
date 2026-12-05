package kg.groceryerp.expiration.domain;

/** Пороги T1–T3 (BR-165, D-017), окно средних продаж (BR-161) и продажа в день срока (BR-020). */
public record RiskRules(int t1Days, int t2Days, int t3Days, int windowDays, boolean blockOnExpiryDay) {

    /** Дни продажи партии, включая сегодня (BR-160): {@code days_left + 1}, при запрете в день срока — {@code days_left}. */
    public int sellDays(int daysLeft) {
        return blockOnExpiryDay ? daysLeft : daysLeft + 1;
    }

    /** Уровень по дням продажи и количеству под риском (BR-165). */
    public RiskLevel level(int sellDays, boolean atRisk) {
        if (sellDays <= 0) {
            return RiskLevel.EXPIRED;
        }
        if (!atRisk) {
            return RiskLevel.LOW;
        }
        if (sellDays <= t1Days) {
            return RiskLevel.CRITICAL;
        }
        if (sellDays <= t2Days) {
            return RiskLevel.HIGH;
        }
        return sellDays <= t3Days ? RiskLevel.MEDIUM : RiskLevel.LOW;
    }
}
