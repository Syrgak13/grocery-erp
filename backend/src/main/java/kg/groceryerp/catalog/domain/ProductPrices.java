package kg.groceryerp.catalog.domain;

import java.math.BigDecimal;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.Money;

/** Розничная цена: больше 0 и не больше 1 000 000,00 (BR-074, AC-CAT-02). Два знака проверяет {@link Money}. */
public final class ProductPrices {

    public static final Money MAX = Money.of(new BigDecimal("1000000.00"));

    private ProductPrices() {
    }

    public static Money validate(Money price) {
        if (price == null || price.isNegative() || price.isZero() || price.compareTo(MAX) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_PRICE, "retailPrice");
        }
        return price;
    }
}
