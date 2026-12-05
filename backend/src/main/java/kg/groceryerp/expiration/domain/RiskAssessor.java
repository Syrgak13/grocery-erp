package kg.groceryerp.expiration.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expiration.api.ExpectedSalesProjection;

/**
 * Оценка риска партий одного товара (BR-160–BR-165, ALGORITHMS §10): прогноз продаж по FEFO для годных
 * незаблокированных партий, остальное — под риском. Заблокированная партия в прогноз не входит, и весь её
 * остаток под риском (§10.3). Для штучных товаров количество под риском округляется вверх до целого (D-038),
 * прогноз продаж остаётся точным.
 */
public final class RiskAssessor {

    private RiskAssessor() {
    }

    /** Партия товара с остатком, в порядке FEFO (срок, приход, id). */
    public record BatchInput(long batchId, LocalDate expiryDate, BigDecimal quantity, boolean blocked) {
    }

    /**
     * Результат по партии. {@code expectedSold} — точный прогноз с 3 знаками; {@code riskQty} — под риском
     * (для PCS — целое вверх, но не больше остатка).
     */
    public record BatchRisk(long batchId, int daysLeft, int sellDays, BigDecimal quantity, BigDecimal expectedSold,
                            BigDecimal riskQty, RiskLevel level, ExpiryGroup group, boolean blocked) {

        public boolean atRisk() {
            return riskQty.signum() > 0;
        }
    }

    public static List<BatchRisk> assess(List<BatchInput> fefoOrdered, BigDecimal dailyDemand, boolean wholeUnits,
                                         LocalDate today, RiskRules rules) {
        List<ExpectedSalesProjection.Batch> sellable = new ArrayList<>();
        for (BatchInput batch : fefoOrdered) {
            int sellDays = rules.sellDays(daysLeft(batch, today));
            if (!batch.blocked() && sellDays > 0) {
                sellable.add(new ExpectedSalesProjection.Batch(batch.batchId(), sellDays, batch.quantity()));
            }
        }
        Map<Long, BigDecimal> sold = new HashMap<>();
        for (var projected : ExpectedSalesProjection.project(dailyDemand, sellable)) {
            sold.put(projected.batchId(), projected.expectedSold());
        }
        List<BatchRisk> result = new ArrayList<>(fefoOrdered.size());
        for (BatchInput batch : fefoOrdered) {
            int daysLeft = daysLeft(batch, today);
            int sellDays = rules.sellDays(daysLeft);
            BigDecimal expected = sold.getOrDefault(batch.batchId(), BigDecimal.ZERO);
            BigDecimal risk = riskQty(batch.quantity(), expected, wholeUnits);
            result.add(new BatchRisk(batch.batchId(), daysLeft, sellDays, batch.quantity(),
                    expected.setScale(3, RoundingMode.HALF_UP), risk, rules.level(sellDays, risk.signum() > 0),
                    ExpiryGroup.of(daysLeft, sellDays, rules), batch.blocked()));
        }
        return result;
    }

    static BigDecimal riskQty(BigDecimal quantity, BigDecimal expectedSold, boolean wholeUnits) {
        BigDecimal remaining = quantity.subtract(expectedSold).max(BigDecimal.ZERO);
        BigDecimal rounded = wholeUnits ? remaining.setScale(0, RoundingMode.CEILING)
                : remaining.setScale(3, RoundingMode.HALF_UP);
        return rounded.min(quantity).setScale(3, RoundingMode.HALF_UP);
    }

    private static int daysLeft(BatchInput batch, LocalDate today) {
        return Math.toIntExact(ChronoUnit.DAYS.between(today, batch.expiryDate()));
    }
}
