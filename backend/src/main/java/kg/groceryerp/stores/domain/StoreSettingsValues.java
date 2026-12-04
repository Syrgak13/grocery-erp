package kg.groceryerp.stores.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Изменяемые настройки магазина (FR-011) как значение: проверка правил, которые нельзя выразить
 * одной аннотацией поля. Диапазоны полей проверяет Bean Validation на DTO, CHECK — база данных.
 */
public record StoreSettingsValues(
        boolean blockOnExpiryDay,
        int expiryT1Days,
        int expiryT2Days,
        int expiryT3Days,
        int riskWindowDays,
        BigDecimal staffDiscountLimitPct,
        int returnWindowDays,
        int defaultLeadTimeDays,
        int defaultOrderCycleDays,
        int defaultSafetyDays,
        int overdueOrderIgnoreDays) {

    public StoreSettingsValues {
        staffDiscountLimitPct = staffDiscountLimitPct.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Пороги «Критично» < «Высокий» < «Средний» (D-017, AC-STORE-08). Нарушение относится к порогу,
     * который не больше предыдущего, — интерфейс подсветит именно его.
     */
    public void validate() {
        if (expiryT2Days <= expiryT1Days) {
            throw BusinessException.forField(ErrorCode.VALIDATION_THRESHOLD_ORDER, "expiryT2Days");
        }
        if (expiryT3Days <= expiryT2Days) {
            throw BusinessException.forField(ErrorCode.VALIDATION_THRESHOLD_ORDER, "expiryT3Days");
        }
    }

    /** Поля для журнала аудита: только то, что изменилось. */
    public static Map<String, Object> difference(StoreSettingsValues from, StoreSettingsValues to, boolean newSide) {
        Map<String, Object> before = from.asMap();
        Map<String, Object> after = to.asMap();
        Map<String, Object> changed = new LinkedHashMap<>();
        after.forEach((key, value) -> {
            if (!value.equals(before.get(key))) {
                changed.put(key, newSide ? value : before.get(key));
            }
        });
        return changed;
    }

    Map<String, Object> asMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("blockOnExpiryDay", blockOnExpiryDay);
        map.put("expiryT1Days", expiryT1Days);
        map.put("expiryT2Days", expiryT2Days);
        map.put("expiryT3Days", expiryT3Days);
        map.put("riskWindowDays", riskWindowDays);
        map.put("staffDiscountLimitPct", staffDiscountLimitPct.toPlainString());
        map.put("returnWindowDays", returnWindowDays);
        map.put("defaultLeadTimeDays", defaultLeadTimeDays);
        map.put("defaultOrderCycleDays", defaultOrderCycleDays);
        map.put("defaultSafetyDays", defaultSafetyDays);
        map.put("overdueOrderIgnoreDays", overdueOrderIgnoreDays);
        return map;
    }
}
