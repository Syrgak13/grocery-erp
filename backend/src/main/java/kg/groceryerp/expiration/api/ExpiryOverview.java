package kg.groceryerp.expiration.api;

/**
 * Число партий по группам списка сроков (FR-141) для панелей (FR-172, FR-173). Только количества, без денег:
 * их может видеть STAFF.
 */
public interface ExpiryOverview {

    record Counts(int expired, int today, int critical, int high, int medium) {
    }

    Counts counts(long storeId);
}
