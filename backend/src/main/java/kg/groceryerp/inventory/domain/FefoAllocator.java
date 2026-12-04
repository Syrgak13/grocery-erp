package kg.groceryerp.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * FEFO (ALGORITHMS §3): какие партии уходят — первым ближайший срок, без срока — после всех со сроком,
 * при равном сроке — раньше принятая. Только физическое распределение: по какой себестоимости, решает
 * {@link WeightedAverageCost} (CLAUDE.md, правило 3). Функция чистая — без обращения к базе.
 *
 * <p>Для недостачи при инвентаризации (BR-034, AC-ADJ-06) заблокированные партии идут в последнюю очередь
 * (D-058): товар из них на полку не выкладывался, недостача вероятнее среди доступных.
 */
public final class FefoAllocator {

    /** Партия-кандидат: срок, время приёмки, остаток и признак блокировки. */
    public record Candidate(long batchId, LocalDate expiryDate, Instant receivedAt, BigDecimal qtyOnHand, boolean blocked) {
    }

    public record Allocation(long batchId, BigDecimal quantity) {
    }

    static final Comparator<Candidate> ORDER = Comparator
            .comparing(Candidate::blocked)
            .thenComparing(Candidate::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Candidate::receivedAt)
            .thenComparingLong(Candidate::batchId);

    private FefoAllocator() {
    }

    /**
     * План расхода {@code quantity} по партиям; сумма частей точно равна количеству (BR-063).
     * Пусто, если остатка всех партий не хватает.
     */
    public static Optional<List<Allocation>> allocate(List<Candidate> candidates, BigDecimal quantity) {
        if (quantity.signum() <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        List<Allocation> plan = new ArrayList<>();
        BigDecimal left = quantity;
        for (Candidate candidate : candidates.stream().filter(c -> c.qtyOnHand().signum() > 0).sorted(ORDER).toList()) {
            BigDecimal take = candidate.qtyOnHand().min(left);
            plan.add(new Allocation(candidate.batchId(), take));
            left = left.subtract(take);
            if (left.signum() == 0) {
                return Optional.of(plan);
            }
        }
        return Optional.empty();
    }
}
