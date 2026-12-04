package kg.groceryerp.returns.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Деньги и сроки возврата (BR-092, BR-093). Доля строки — {@code round2(значение × кол-во / продано)};
 * возврат, закрывающий строку, забирает остаток, поэтому сумма возвратов точно равна значению строки (AC-RET-02).
 * Тем же правилом делятся себестоимость и скидки строки, чтобы отчёты сходились до копейки.
 */
public final class ReturnMath {

    private ReturnMath() {
    }

    /**
     * Доля {@code lineValue} для возврата {@code quantity} из {@code sold}, если раньше вернули {@code priorQty} на
     * {@code priorShares}. Не больше ещё не возвращённого остатка: при копеечных строках округление
     * частичных долей вверх не может сделать последнюю долю отрицательной.
     */
    public static BigDecimal share(BigDecimal lineValue, BigDecimal priorShares, BigDecimal sold, BigDecimal priorQty,
                                   BigDecimal quantity) {
        BigDecimal rest = lineValue.subtract(priorShares).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        if (priorQty.add(quantity).compareTo(sold) >= 0) {
            return rest;
        }
        BigDecimal part = lineValue.multiply(quantity).divide(sold, 2, RoundingMode.HALF_UP);
        return part.min(rest);
    }

    /**
     * BR-091, AC-RET-01: вернуть можно не больше, чем продано минус уже возвращено; иначе 422 RETURN_QTY_EXCEEDED
     * с {@code params.available} у поля.
     */
    public static void requireReturnable(BigDecimal quantity, BigDecimal sold, BigDecimal returned, String field) {
        BigDecimal available = sold.subtract(returned);
        if (quantity.compareTo(available) > 0) {
            throw BusinessException.forField(ErrorCode.RETURN_QTY_EXCEEDED, field,
                    Map.of("available", available.stripTrailingZeros().toPlainString()));
        }
    }

    /** Последний день, когда ещё можно вернуть товар по чеку дня {@code saleDate} (BR-092, окно 0–30 дней). */
    public static LocalDate lastReturnDay(LocalDate saleDate, int windowDays) {
        return saleDate.plusDays(windowDays);
    }

    /** AC-RET-05: окно 14 дней, чеку 15 дней — возврат уже нельзя. */
    public static boolean windowExpired(LocalDate saleDate, int windowDays, LocalDate today) {
        return ChronoUnit.DAYS.between(saleDate, today) > windowDays;
    }
}
