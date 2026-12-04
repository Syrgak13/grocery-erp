package kg.groceryerp.purchases.web;

/** Подтверждения предупреждений при проведении (API.md §5.5, BR-193, FR-055). */
public record PostPurchaseRequest(Boolean confirmZeroCost, Boolean confirmSuspiciousExpiry) {

    boolean zeroCost() {
        return Boolean.TRUE.equals(confirmZeroCost);
    }

    boolean suspiciousExpiry() {
        return Boolean.TRUE.equals(confirmSuspiciousExpiry);
    }
}
