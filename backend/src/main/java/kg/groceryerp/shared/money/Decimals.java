package kg.groceryerp.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/** Общие правила десятичных значений (CLAUDE.md, правило 1): только BigDecimal, округление HALF_UP. */
final class Decimals {

    static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private Decimals() {
    }

    /**
     * Строгий разбор значения из API: число в обычной записи (без экспоненты)
     * и не больше {@code maxScale} значащих знаков после запятой. Лишние знаки не округляются молча.
     */
    static BigDecimal parseStrict(String text, int maxScale, ErrorCode error) {
        if (text == null || text.isBlank() || text.indexOf('e') >= 0 || text.indexOf('E') >= 0) {
            throw new BusinessException(error, Map.of("scale", maxScale));
        }
        BigDecimal value;
        try {
            value = new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(error, Map.of("scale", maxScale));
        }
        if (value.stripTrailingZeros().scale() > maxScale) {
            throw new BusinessException(error, Map.of("scale", maxScale));
        }
        return value.setScale(maxScale, ROUNDING);
    }
}
