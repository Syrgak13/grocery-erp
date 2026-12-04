package kg.groceryerp.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Деньги чека (ALGORITHMS §6, BR-064, BR-073, BR-080–BR-085). Чистые функции: одинаковый расчёт для
 * предварительного расчёта и проведения. Деньги — 2 знака HALF_UP, проценты — до 2 знаков.
 */
public final class SaleMath {

    static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** BR-074: сумма чека не больше 10 000 000,00. */
    public static final BigDecimal MAX_TOTAL = new BigDecimal("10000000.00");

    /** Часть строки из одной партии: количество и цена (розничная или уценка). */
    public record Part(BigDecimal quantity, BigDecimal price) {
    }

    /** Ручная скидка строки; {@code value} — процент 0–100 или сумма. */
    public record Discount(DiscountType type, BigDecimal value) {
    }

    public record LineInput(BigDecimal basePrice, BigDecimal quantity, List<Part> parts, Discount discount,
                            BigDecimal unitCost) {
    }

    /** Итоги строки: {@code markdown} — разница из-за уценки, уже учтённая в {@code gross}. */
    public record LineResult(BigDecimal gross, BigDecimal markdown, BigDecimal lineDiscount, BigDecimal receiptDiscount,
                             BigDecimal total, BigDecimal costAmount, boolean belowCost) {
    }

    public record Result(List<LineResult> lines, BigDecimal gross, BigDecimal discount, BigDecimal total,
                         BigDecimal costAmount) {
    }

    /** Кто считает чек: OWNER без лимита, STAFF — с лимитом магазина в процентах (BR-081). */
    public record Actor(boolean owner, BigDecimal staffLimitPct) {
    }

    private SaleMath() {
    }

    public static Result calculate(List<LineInput> lines, BigDecimal receiptPct, Actor actor) {
        if (receiptPct != null && (receiptPct.signum() < 0 || receiptPct.compareTo(HUNDRED) > 0)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "receiptDiscountPct", Map.of("min", 0, "max", 100));
        }
        if (!actor.owner() && receiptPct != null && receiptPct.compareTo(actor.staffLimitPct()) > 0) {
            throw limit("receiptDiscountPct", actor);
        }
        int n = lines.size();
        BigDecimal[] gross = new BigDecimal[n];
        BigDecimal[] markdown = new BigDecimal[n];
        BigDecimal[] lineDisc = new BigDecimal[n];
        BigDecimal[] net = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            LineInput line = lines.get(i);
            BigDecimal g = BigDecimal.ZERO.setScale(2);
            BigDecimal atBase = BigDecimal.ZERO.setScale(2);
            for (Part part : line.parts()) {
                g = g.add(money(part.quantity().multiply(part.price())));
                atBase = atBase.add(money(part.quantity().multiply(line.basePrice())));
            }
            gross[i] = g;
            markdown[i] = atBase.subtract(g).max(BigDecimal.ZERO.setScale(2));
            lineDisc[i] = lineDiscount(line.discount(), g, "lines[" + i + "].discount");
            net[i] = g.subtract(lineDisc[i]);
        }
        BigDecimal[] part = receiptParts(net, receiptPct);
        List<LineResult> results = new ArrayList<>();
        BigDecimal totalGross = BigDecimal.ZERO.setScale(2);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        BigDecimal cost = BigDecimal.ZERO.setScale(2);
        for (int i = 0; i < n; i++) {
            String field = "lines[" + i + "].discount";
            BigDecimal lineTotal = net[i].subtract(part[i]);
            if (lineTotal.signum() < 0) {
                throw BusinessException.forField(ErrorCode.DISCOUNT_EXCEEDS_AMOUNT, field);
            }
            BigDecimal manual = lineDisc[i].add(part[i]);
            // ALGORITHMS §6.3: лимит STAFF — по совокупной ручной скидке строки
            if (!actor.owner() && manual.signum() > 0 && (gross[i].signum() == 0
                    || manual.multiply(HUNDRED).compareTo(actor.staffLimitPct().multiply(gross[i])) > 0)) {
                throw limit(field, actor);
            }
            if (!actor.owner() && lineTotal.signum() == 0 && gross[i].signum() > 0) {
                throw BusinessException.forField(ErrorCode.ZERO_TOTAL_NOT_ALLOWED, field);
            }
            BigDecimal lineCost = money(lines.get(i).quantity().multiply(lines.get(i).unitCost()));
            results.add(new LineResult(gross[i], markdown[i], lineDisc[i], part[i], lineTotal, lineCost,
                    lineTotal.compareTo(lineCost) < 0));
            totalGross = totalGross.add(gross[i]);
            total = total.add(lineTotal);
            cost = cost.add(lineCost);
        }
        if (total.compareTo(MAX_TOTAL) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_TOTAL.toPlainString()));
        }
        return new Result(results, totalGross, totalGross.subtract(total), total, cost);
    }

    /** Сдача при оплате наличными (AC-POS-05): получено меньше суммы — CASH_INSUFFICIENT. */
    public static BigDecimal change(BigDecimal total, BigDecimal cashReceived) {
        if (cashReceived == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "cashReceived");
        }
        if (cashReceived.compareTo(total) < 0) {
            throw BusinessException.forField(ErrorCode.CASH_INSUFFICIENT, "cashReceived",
                    Map.of("total", total.toPlainString()));
        }
        return cashReceived.subtract(total);
    }

    static BigDecimal lineDiscount(Discount discount, BigDecimal gross, String field) {
        if (discount == null || discount.type() == null || discount.value() == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal value = discount.value();
        if (value.signum() < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + ".value", Map.of("min", 0));
        }
        if (discount.type() == DiscountType.PERCENT) {
            if (value.compareTo(HUNDRED) > 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + ".value", Map.of("min", 0, "max", 100));
            }
            return money(gross.multiply(value).divide(HUNDRED));
        }
        BigDecimal amount = value.setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(gross) > 0) {
            throw BusinessException.forField(ErrorCode.DISCOUNT_EXCEEDS_AMOUNT, field + ".value");
        }
        return amount;
    }

    /**
     * BR-082: части скидки чека пропорциональны суммам строк после строковых скидок; разница округления
     * добавляется к строке с наибольшей суммой (первой из равных). Сумма частей = round2(Σ net × %).
     */
    static BigDecimal[] receiptParts(BigDecimal[] net, BigDecimal pct) {
        BigDecimal[] part = new BigDecimal[net.length];
        BigDecimal sumNet = BigDecimal.ZERO;
        BigDecimal sumParts = BigDecimal.ZERO.setScale(2);
        int largest = 0;
        for (int i = 0; i < net.length; i++) {
            part[i] = pct == null ? BigDecimal.ZERO.setScale(2) : money(net[i].multiply(pct).divide(HUNDRED));
            sumNet = sumNet.add(net[i]);
            sumParts = sumParts.add(part[i]);
            if (net[i].compareTo(net[largest]) > 0) {
                largest = i;
            }
        }
        if (pct != null && net.length > 0) {
            BigDecimal target = money(sumNet.multiply(pct).divide(HUNDRED));
            part[largest] = part[largest].add(target.subtract(sumParts));
        }
        return part;
    }

    static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static BusinessException limit(String field, Actor actor) {
        return BusinessException.forField(ErrorCode.DISCOUNT_LIMIT_EXCEEDED, field,
                Map.of("limit", actor.staffLimitPct().stripTrailingZeros().toPlainString()));
    }
}
