package kg.groceryerp.stores.web;

import kg.groceryerp.stores.application.StoreSnapshot;
import kg.groceryerp.stores.domain.StoreSettingsValues;

/**
 * Магазин для STAFF (ROLE_PERMISSIONS §2): название, адрес, пороги сроков, свой лимит скидки.
 * Телефона, параметров пополнения и версии здесь нет.
 */
public record StoreStaffView(
        long id,
        String name,
        String address,
        String currency,
        String timeZone,
        int expiryT1Days,
        int expiryT2Days,
        int expiryT3Days,
        String staffDiscountLimitPct) implements StoreView {

    static StoreStaffView of(StoreSnapshot snapshot) {
        var store = snapshot.store();
        StoreSettingsValues values = snapshot.settings().values();
        return new StoreStaffView(store.getId(), store.getName(), store.getAddress(), store.getCurrency(),
                store.getTimeZone(), values.expiryT1Days(), values.expiryT2Days(), values.expiryT3Days(),
                values.staffDiscountLimitPct().toPlainString());
    }
}
