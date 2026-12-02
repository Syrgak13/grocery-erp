package kg.groceryerp.shared.money;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.math.BigDecimal;
import java.util.Objects;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Себестоимость единицы товара: 4 знака после запятой (BR-070, BR-071).
 * Средневзвешенная себестоимость (D-001) хранится с этой точностью, а сумма себестоимости
 * продажи округляется до 2 знаков только при умножении на количество.
 */
public record UnitCost(BigDecimal amount) implements Comparable<UnitCost> {

    public static final int SCALE = 4;
    public static final UnitCost ZERO = new UnitCost(BigDecimal.ZERO);

    public UnitCost {
        Objects.requireNonNull(amount, "amount");
        amount = amount.setScale(SCALE, Decimals.ROUNDING);
    }

    public static UnitCost of(BigDecimal amount) {
        return new UnitCost(amount);
    }

    @JsonCreator
    public static UnitCost parse(String text) {
        return new UnitCost(Decimals.parseStrict(text, SCALE, ErrorCode.VALIDATION_AMOUNT));
    }

    /** Себестоимость количества: {@code 57.5000 × 3.000 = 172.50}. */
    public Money totalFor(Quantity quantity) {
        return Money.of(amount.multiply(quantity.value()));
    }

    @Override
    public int compareTo(UnitCost other) {
        return amount.compareTo(other.amount);
    }

    @JsonValue
    @Override
    public String toString() {
        return amount.toPlainString();
    }
}
