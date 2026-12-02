package kg.groceryerp.shared.money;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.math.BigDecimal;
import java.util.Objects;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Денежная сумма в сомах: 2 знака после запятой, округление HALF_UP (BR-005, BR-070).
 * В JSON — строка {@code "1234.56"}, в БД — {@code numeric(14,2)}.
 */
public record Money(BigDecimal amount) implements Comparable<Money> {

    public static final int SCALE = 2;
    public static final Money ZERO = new Money(BigDecimal.ZERO);

    public Money {
        Objects.requireNonNull(amount, "amount");
        amount = amount.setScale(SCALE, Decimals.ROUNDING);
    }

    /** Результат вычисления: округляется до 2 знаков. */
    public static Money of(BigDecimal amount) {
        return new Money(amount);
    }

    /** Значение из запроса: больше 2 знаков — ошибка {@code VALIDATION_AMOUNT}, а не тихое округление. */
    @JsonCreator
    public static Money parse(String text) {
        return new Money(Decimals.parseStrict(text, SCALE, ErrorCode.VALIDATION_AMOUNT));
    }

    public Money plus(Money other) {
        return new Money(amount.add(other.amount));
    }

    public Money minus(Money other) {
        return new Money(amount.subtract(other.amount));
    }

    /** Умножение на количество или коэффициент с округлением результата до копеек (тыйынов). */
    public Money times(BigDecimal factor) {
        return new Money(amount.multiply(factor));
    }

    public Money negate() {
        return new Money(amount.negate());
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    @Override
    public int compareTo(Money other) {
        return amount.compareTo(other.amount);
    }

    @JsonValue
    @Override
    public String toString() {
        return amount.toPlainString();
    }
}
