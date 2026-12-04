package kg.groceryerp.returns.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * В какие партии вернуть количество строки (D-035, ALGORITHMS §5.3 п. 5–6): распределения строки продажи в
 * порядке, обратном FEFO, — сначала партия с самым поздним сроком, она вероятнее всего ещё годна, — в пределах
 * ещё не возвращённого по каждому распределению. Часть в истёкшую партию — всегда брак (BR-094, FR-117).
 */
public final class ReturnPlanner {

    /** Распределение строки продажи: {@code expiryDate} — срок партии ({@code null} без учёта сроков). */
    public record Source(long allocationId, long batchId, LocalDate expiryDate, boolean expired, BigDecimal returnable) {
    }

    /** Часть возврата: {@code forced} — брак из-за истёкшей партии при выбранном SALEABLE. */
    public record Planned(long allocationId, long batchId, BigDecimal quantity, boolean damaged, boolean forced) {
    }

    /** Обратный FEFO: поздний срок раньше, без срока — как самый поздний; при равенстве — позже проданное. */
    static final Comparator<Source> REVERSE_FEFO = Comparator
            .comparing(Source::expiryDate, Comparator.nullsFirst(Comparator.<LocalDate>reverseOrder()))
            .thenComparing(Comparator.comparingLong(Source::allocationId).reversed());

    private ReturnPlanner() {
    }

    /** Порядок распределений, в котором возврат их заполняет. */
    public static List<Source> order(List<Source> sources) {
        return sources.stream().sorted(REVERSE_FEFO).toList();
    }

    /** Сколько из возвращаемого можно принять годным: части в неистёкших партиях идут первыми. */
    public static BigDecimal saleableLimit(List<Source> sources) {
        return sources.stream().filter(s -> !s.expired()).map(Source::returnable).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Распределяет {@code quantity}; вызывающий уже проверил, что оно не больше суммы {@code returnable}
     * (BR-091), иначе бросает {@link IllegalArgumentException}.
     */
    public static List<Planned> plan(List<Source> sources, BigDecimal quantity, ReturnCondition condition) {
        List<Planned> result = new ArrayList<>();
        BigDecimal left = quantity;
        for (Source source : order(sources)) {
            if (left.signum() <= 0) {
                break;
            }
            if (source.returnable().signum() <= 0) {
                continue;
            }
            BigDecimal take = left.min(source.returnable());
            boolean damaged = condition == ReturnCondition.DAMAGED || source.expired();
            boolean forced = condition == ReturnCondition.SALEABLE && source.expired();
            result.add(new Planned(source.allocationId(), source.batchId(), take, damaged, forced));
            left = left.subtract(take);
        }
        if (left.signum() > 0) {
            throw new IllegalArgumentException("quantity exceeds returnable allocations");
        }
        return result;
    }
}
