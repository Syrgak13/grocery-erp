package kg.groceryerp.replenishment.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Объяснимое пополнение одного товара (BR-170–BR-177, ALGORITHMS §11.1). Чистая функция: все числа
 * объяснения возвращаются вместе с результатом, чтобы экран показал, откуда взялось количество (FR-192).
 *
 * <pre>
 * SS = D × safety_days; ROP = D × L + SS; T = D × (L + R) + SS
 * A = годный остаток − Σ риск партий с sell_days ≤ L; need = T − (A + E)
 * rec = ceil(need / кратность) × кратность, не меньше минимального заказа;
 * для товара со сроком: не больше cap = D × срок годности, с округлением вниз до кратности (D-039)
 * </pre>
 *
 * Количества — 3 знака HALF_UP; D приходит с 4 знаками.
 */
public final class ReplenishmentCalculator {

    /** История короче этого числа дней — пометка LOW_DATA (BR-176). */
    public static final int LOW_DATA_DAYS = 14;
    private static final BigDecimal WEIGHT_STEP = new BigDecimal("0.001");

    private ReplenishmentCalculator() {
    }

    /** Партия годного незаблокированного остатка: дни продажи (BR-160) и количество под риском (BR-162). */
    public record BatchRisk(int sellDays, BigDecimal riskQty) {
    }

    /**
     * @param dailyDemand    D
     * @param periodDays     N — дни, за которые посчитан D
     * @param leadTimeDays   L
     * @param orderCycleDays R
     * @param safetyDays     страховой запас в днях до ограничения сроком годности
     * @param goodStock      остаток годных незаблокированных партий
     * @param batches        партии этого остатка с риском (для товаров без срока — пусто)
     * @param expected       E — ожидаемые поставки в горизонте
     * @param orderMultiple  кратность или {@code null}
     * @param minOrderQty    минимальный заказ или {@code null}
     * @param shelfLifeDays  срок годности по умолчанию (только у товаров с учётом сроков) или {@code null}
     * @param wholeUnits     штучный товар
     */
    public record Input(BigDecimal dailyDemand, int periodDays, int leadTimeDays, int orderCycleDays, int safetyDays,
                        BigDecimal goodStock, List<BatchRisk> batches, BigDecimal expected, BigDecimal orderMultiple,
                        BigDecimal minOrderQty, Integer shelfLifeDays, boolean wholeUnits) {
    }

    /**
     * Результат с объяснением. {@code recommended} — {@code false}, если D = 0 или need ≤ 0; тогда
     * {@code result} = 0. {@code cap} — {@code null} у товара без срока годности.
     */
    public record Result(BigDecimal dailyDemand, int periodDays, int leadTimeDays, int orderCycleDays,
                         int safetyDays, BigDecimal safetyStock, BigDecimal reorderPoint, BigDecimal target,
                         BigDecimal stock, BigDecimal expiringBeforeDelivery, BigDecimal available,
                         BigDecimal expected, BigDecimal need, BigDecimal multiple, BigDecimal minOrder,
                         BigDecimal cap, BigDecimal result, boolean recommended, List<ReplenishmentFlag> flags) {

        public boolean urgent() {
            return flags.contains(ReplenishmentFlag.URGENT);
        }
    }

    public static Result calculate(Input in) {
        BigDecimal d = in.dailyDemand();
        int safetyDays = in.safetyDays();
        if (in.shelfLifeDays() != null) {
            safetyDays = Math.min(safetyDays, in.shelfLifeDays() / 2);
        }
        BigDecimal ss = qty(d.multiply(BigDecimal.valueOf(safetyDays)));
        BigDecimal rop = qty(d.multiply(BigDecimal.valueOf(in.leadTimeDays())).add(ss));
        BigDecimal target = qty(d.multiply(BigDecimal.valueOf(in.leadTimeDays() + (long) in.orderCycleDays())).add(ss));
        BigDecimal expiring = in.batches().stream()
                .filter(b -> b.sellDays() <= in.leadTimeDays())
                .map(BatchRisk::riskQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal stock = qty(in.goodStock());
        BigDecimal available = qty(stock.subtract(expiring).max(BigDecimal.ZERO));
        BigDecimal expected = qty(in.expected());
        BigDecimal need = qty(target.subtract(available.add(expected)));
        BigDecimal multiple = multiple(in.orderMultiple(), in.wholeUnits());
        BigDecimal minOrder = in.minOrderQty() == null ? BigDecimal.ZERO.setScale(3) : qty(in.minOrderQty());
        BigDecimal cap = in.shelfLifeDays() == null ? null
                : qty(d.multiply(BigDecimal.valueOf(in.shelfLifeDays())));

        List<ReplenishmentFlag> flags = new ArrayList<>();
        boolean recommended = d.signum() > 0 && need.signum() > 0;
        BigDecimal result = BigDecimal.ZERO.setScale(3);
        if (recommended) {
            if (available.compareTo(rop) <= 0) {
                flags.add(ReplenishmentFlag.URGENT);
            }
            result = roundUp(need, multiple).max(minOrder);
            if (cap != null && result.compareTo(cap) > 0) {
                result = roundDown(cap, multiple);
                flags.add(ReplenishmentFlag.CAPPED_BY_SHELF_LIFE);
                if (result.compareTo(minOrder) < 0) {
                    flags.add(ReplenishmentFlag.MIN_ORDER_EXCEEDS_SHELF_LIFE);
                }
            }
            if (in.wholeUnits()) {
                result = result.setScale(0, RoundingMode.FLOOR).setScale(3);
            }
        }
        if (in.periodDays() < LOW_DATA_DAYS && d.signum() > 0) {
            flags.add(ReplenishmentFlag.LOW_DATA);
        }
        return new Result(d, in.periodDays(), in.leadTimeDays(), in.orderCycleDays(), safetyDays, ss, rop, target,
                stock, qty(expiring), available, expected, need, multiple, minOrder, cap, qty(result), recommended,
                List.copyOf(flags));
    }

    /** Кратность: заданная или 1 для штучных, 0,001 для весовых (§11.4); у штучных не меньше 1 и целая вверх. */
    static BigDecimal multiple(BigDecimal configured, boolean wholeUnits) {
        if (configured == null || configured.signum() <= 0) {
            return wholeUnits ? BigDecimal.ONE.setScale(3) : WEIGHT_STEP;
        }
        BigDecimal value = wholeUnits ? configured.setScale(0, RoundingMode.CEILING).max(BigDecimal.ONE) : configured;
        return qty(value);
    }

    static BigDecimal roundUp(BigDecimal value, BigDecimal multiple) {
        return qty(value.divide(multiple, 0, RoundingMode.CEILING).multiply(multiple));
    }

    static BigDecimal roundDown(BigDecimal value, BigDecimal multiple) {
        return qty(value.divide(multiple, 0, RoundingMode.FLOOR).multiply(multiple));
    }

    private static BigDecimal qty(BigDecimal value) {
        return value.setScale(3, RoundingMode.HALF_UP);
    }
}
