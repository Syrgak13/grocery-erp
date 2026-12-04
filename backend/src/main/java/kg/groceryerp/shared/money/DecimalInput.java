package kg.groceryerp.shared.money;

import java.math.BigDecimal;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/** Строгий разбор числа из строки запроса с ошибкой у конкретного поля (CLAUDE.md, правило 1). */
public final class DecimalInput {

    private DecimalInput() {
    }

    /**
     * Число в обычной записи (без экспоненты) и не больше {@code maxScale} знаков после запятой; хранится
     * с {@code storeScale} знаками. Пусто — {@code VALIDATION_REQUIRED}, иначе {@code error} у поля.
     */
    public static BigDecimal parse(String text, int maxScale, int storeScale, ErrorCode error, String field) {
        if (text == null || text.isBlank()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field);
        }
        BigDecimal value;
        try {
            if (text.indexOf('e') >= 0 || text.indexOf('E') >= 0) {
                throw new NumberFormatException();
            }
            value = new BigDecimal(text.strip());
        } catch (NumberFormatException e) {
            throw BusinessException.forField(error, field, Map.of("scale", maxScale));
        }
        if (value.stripTrailingZeros().scale() > maxScale) {
            throw BusinessException.forField(error, field, Map.of("scale", maxScale));
        }
        return value.setScale(storeScale, Decimals.ROUNDING);
    }

    /** Количество по единице товара: штучный (PCS) — только целое, весовой — до 3 знаков (BR-061). */
    public static BigDecimal quantity(String text, String unit, String field) {
        return parse(text, "PCS".equals(unit) ? 0 : 3, 3, ErrorCode.VALIDATION_QUANTITY_SCALE, field);
    }
}
