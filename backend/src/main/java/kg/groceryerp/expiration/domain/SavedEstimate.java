package kg.groceryerp.expiration.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * «Сохранено от просрочки» по одной партии (BR-167, ALGORITHMS §10.4): себестоимость единиц, проданных из партии
 * после того, как она получила уровень CRITICAL или HIGH, но не больше количества под риском в тот момент.
 * Себестоимость — из строк чеков. Это оценка, а не доказанный эффект.
 */
public final class SavedEstimate {

    private SavedEstimate() {
    }

    /** Продано из партии за день и себестоимость этих единиц; дни — по возрастанию. */
    public record DaySale(BigDecimal quantity, BigDecimal cost) {
    }

    public record Saved(BigDecimal soldAfter, BigDecimal counted, BigDecimal amount) {
    }

    public static Saved of(BigDecimal riskQtyAtEvent, List<DaySale> salesAfterEvent) {
        BigDecimal left = riskQtyAtEvent;
        BigDecimal soldAfter = BigDecimal.ZERO;
        BigDecimal amount = BigDecimal.ZERO;
        for (DaySale day : salesAfterEvent) {
            soldAfter = soldAfter.add(day.quantity());
            if (left.signum() <= 0 || day.quantity().signum() <= 0) {
                continue;
            }
            BigDecimal taken = day.quantity().min(left);
            amount = amount.add(day.cost().multiply(taken).divide(day.quantity(), 6, RoundingMode.HALF_UP));
            left = left.subtract(taken);
        }
        BigDecimal counted = riskQtyAtEvent.subtract(left);
        return new Saved(soldAfter, counted, amount.setScale(2, RoundingMode.HALF_UP));
    }
}
