package kg.groceryerp.stores.web;

import kg.groceryerp.stores.application.StoreSnapshot;
import kg.groceryerp.stores.domain.StoreSettingsValues;

/** Магазин и все настройки — для OWNER (FR-011). Проценты — строкой с 2 знаками (API.md §1). */
public record StoreOwnerView(
        long id,
        String name,
        String address,
        String phone,
        String currency,
        String timeZone,
        boolean blockOnExpiryDay,
        int expiryT1Days,
        int expiryT2Days,
        int expiryT3Days,
        int riskWindowDays,
        String staffDiscountLimitPct,
        int returnWindowDays,
        int defaultLeadTimeDays,
        int defaultOrderCycleDays,
        int defaultSafetyDays,
        int overdueOrderIgnoreDays,
        long version) implements StoreView {

    static StoreOwnerView of(StoreSnapshot snapshot) {
        var store = snapshot.store();
        StoreSettingsValues values = snapshot.settings().values();
        return new StoreOwnerView(store.getId(), store.getName(), store.getAddress(), store.getPhone(),
                store.getCurrency(), store.getTimeZone(), values.blockOnExpiryDay(), values.expiryT1Days(),
                values.expiryT2Days(), values.expiryT3Days(), values.riskWindowDays(),
                values.staffDiscountLimitPct().toPlainString(), values.returnWindowDays(),
                values.defaultLeadTimeDays(), values.defaultOrderCycleDays(), values.defaultSafetyDays(),
                values.overdueOrderIgnoreDays(), snapshot.settings().getVersion());
    }
}
