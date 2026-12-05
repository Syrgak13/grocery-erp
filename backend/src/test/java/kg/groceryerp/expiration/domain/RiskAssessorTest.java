package kg.groceryerp.expiration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.expiration.api.ExpectedSalesProjection;
import kg.groceryerp.expiration.domain.RiskAssessor.BatchInput;
import kg.groceryerp.expiration.domain.RiskAssessor.BatchRisk;
import org.junit.jupiter.api.Test;

/** Примеры ALGORITHMS §10.2 и пограничные случаи §10.3. */
class RiskAssessorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);
    private static final RiskRules RULES = new RiskRules(3, 7, 14, 28, false);

    private static BatchInput batch(long id, LocalDate expiry, String qty) {
        return new BatchInput(id, expiry, new BigDecimal(qty), false);
    }

    @Test
    void AC_RISK_01_twoPerDayTenPiecesThreeDaysLeavesFourAtRiskCritical() {
        // sell_days = 3 при разрешённой продаже в день срока: срок через 2 дня
        List<BatchRisk> risks = RiskAssessor.assess(List.of(batch(1, TODAY.plusDays(2), "10")), new BigDecimal("2"),
                true, TODAY, RULES);
        BatchRisk risk = risks.getFirst();
        assertThat(risk.sellDays()).isEqualTo(3);
        assertThat(risk.expectedSold()).isEqualByComparingTo("6");
        assertThat(risk.riskQty()).isEqualByComparingTo("4");
        assertThat(risk.riskQty().multiply(new BigDecimal("40.0000"))).isEqualByComparingTo("160.00");
        assertThat(risk.level()).isEqualTo(RiskLevel.CRITICAL);
    }

    @Test
    void AC_RISK_02_earlierBatchEatsDemandBeforeTheLaterOne() {
        List<BatchRisk> risks = RiskAssessor.assess(List.of(batch(1, TODAY.plusDays(1), "5"),
                batch(2, TODAY.plusDays(4), "12")), new BigDecimal("3"), true, TODAY, RULES);
        assertThat(risks.get(0).expectedSold()).isEqualByComparingTo("5");
        assertThat(risks.get(0).riskQty()).isZero();
        assertThat(risks.get(1).expectedSold()).isEqualByComparingTo("10");
        assertThat(risks.get(1).riskQty()).isEqualByComparingTo("2");
    }

    @Test
    void threeBatchesWithFractionalDemand_D_038_roundsPiecesUp() {
        List<BatchRisk> risks = RiskAssessor.assess(List.of(batch(1, TODAY, "4"), batch(2, TODAY.plusDays(3), "6"),
                batch(3, TODAY.plusDays(9), "20")), new BigDecimal("1.5"), true, TODAY, RULES);
        assertThat(risks).extracting(BatchRisk::expectedSold).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("1.5"), new BigDecimal("4.5"), new BigDecimal("9"));
        assertThat(risks).extracting(BatchRisk::riskQty).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("3"), new BigDecimal("2"), new BigDecimal("11"));
        assertThat(risks).extracting(BatchRisk::level)
                .containsExactly(RiskLevel.CRITICAL, RiskLevel.HIGH, RiskLevel.MEDIUM);
        assertThat(risks.get(0).riskQty().multiply(new BigDecimal("35.5000"))).isEqualByComparingTo("106.50");
    }

    @Test
    void weightGoodsKeepThreeDecimals() {
        BatchRisk risk = RiskAssessor.assess(List.of(batch(1, TODAY.plusDays(1), "5.250")), new BigDecimal("1.1"),
                false, TODAY, RULES).getFirst();
        assertThat(risk.riskQty()).isEqualByComparingTo("3.050");
    }

    @Test
    void noSalesPutsEverythingAtRisk() {
        BatchRisk risk = RiskAssessor.assess(List.of(batch(1, TODAY.plusDays(5), "7")), BigDecimal.ZERO, true, TODAY,
                RULES).getFirst();
        assertThat(risk.expectedSold()).isZero();
        assertThat(risk.riskQty()).isEqualByComparingTo("7");
        assertThat(risk.level()).isEqualTo(RiskLevel.HIGH);
    }

    @Test
    void blockedBatchIsOutOfTheForecastAndFullyAtRisk() {
        List<BatchRisk> risks = RiskAssessor.assess(List.of(new BatchInput(1, TODAY.plusDays(1), new BigDecimal("4"), true),
                batch(2, TODAY.plusDays(2), "6")), new BigDecimal("2"), true, TODAY, RULES);
        assertThat(risks.get(0).riskQty()).isEqualByComparingTo("4");
        assertThat(risks.get(0).blocked()).isTrue();
        // Заблокированная партия не «съедает» спрос: вторая продаёт 2 × 3 = 6
        assertThat(risks.get(1).riskQty()).isZero();
        assertThat(risks.get(1).level()).isEqualTo(RiskLevel.LOW);
    }

    @Test
    void expiredBatchIsExpiredAndDoesNotConsumeDemand() {
        List<BatchRisk> risks = RiskAssessor.assess(List.of(batch(1, TODAY.minusDays(1), "3"),
                batch(2, TODAY.plusDays(1), "4")), new BigDecimal("2"), true, TODAY, RULES);
        assertThat(risks.get(0).level()).isEqualTo(RiskLevel.EXPIRED);
        assertThat(risks.get(0).riskQty()).isEqualByComparingTo("3");
        assertThat(risks.get(1).riskQty()).isZero();
    }

    @Test
    void blockOnExpiryDayMakesTodaysBatchExpired() {
        RiskRules blocking = new RiskRules(3, 7, 14, 28, true);
        BatchRisk risk = RiskAssessor.assess(List.of(batch(1, TODAY, "2")), BigDecimal.ONE, true, TODAY, blocking)
                .getFirst();
        assertThat(risk.sellDays()).isZero();
        assertThat(risk.level()).isEqualTo(RiskLevel.EXPIRED);
        assertThat(risk.group()).isEqualTo(ExpiryGroup.EXPIRED);
    }

    @Test
    void farBatchWithRiskIsLow() {
        BatchRisk risk = RiskAssessor.assess(List.of(batch(1, TODAY.plusDays(400), "100")), BigDecimal.ZERO, true,
                TODAY, RULES).getFirst();
        assertThat(risk.level()).isEqualTo(RiskLevel.LOW);
        assertThat(risk.group()).isNull();
    }

    @Test
    void projectionIsExactAndShared() {
        var projected = ExpectedSalesProjection.project(new BigDecimal("1.5"), List.of(
                new ExpectedSalesProjection.Batch(1, 1, new BigDecimal("4")),
                new ExpectedSalesProjection.Batch(2, 4, new BigDecimal("6"))));
        assertThat(projected.get(0).remaining()).isEqualByComparingTo("2.5");
        assertThat(projected.get(1).expectedSold()).isEqualByComparingTo("4.5");
    }
}
