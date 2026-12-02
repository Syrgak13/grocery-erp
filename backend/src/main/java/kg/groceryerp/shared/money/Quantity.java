package kg.groceryerp.shared.money;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.math.BigDecimal;
import java.util.Objects;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Количество товара: 3 знака после запятой — 1 г или 1 мл (BR-061).
 * Для штучных товаров (PCS) допустимы только целые значения — это проверяет каталог по единице товара.
 */
public record Quantity(BigDecimal value) implements Comparable<Quantity> {

    public static final int SCALE = 3;
    public static final Quantity ZERO = new Quantity(BigDecimal.ZERO);

    public Quantity {
        Objects.requireNonNull(value, "value");
        value = value.setScale(SCALE, Decimals.ROUNDING);
    }

    public static Quantity of(BigDecimal value) {
        return new Quantity(value);
    }

    @JsonCreator
    public static Quantity parse(String text) {
        return new Quantity(Decimals.parseStrict(text, SCALE, ErrorCode.VALIDATION_QUANTITY_SCALE));
    }

    public Quantity plus(Quantity other) {
        return new Quantity(value.add(other.value));
    }

    public Quantity minus(Quantity other) {
        return new Quantity(value.subtract(other.value));
    }

    public boolean isWhole() {
        return value.stripTrailingZeros().scale() <= 0;
    }

    public boolean isPositive() {
        return value.signum() > 0;
    }

    public boolean isNegative() {
        return value.signum() < 0;
    }

    @Override
    public int compareTo(Quantity other) {
        return value.compareTo(other.value);
    }

    @JsonValue
    @Override
    public String toString() {
        return value.toPlainString();
    }
}
