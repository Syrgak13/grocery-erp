package kg.groceryerp.finance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Формулы ALGORITHMS §9.1 и пример §9.2. */
class ProfitMathTest {

    private static BigDecimal m(String value) {
        return new BigDecimal(value);
    }

    @Test
    void AC_REP_03_operatingProfitIsGrossProfitMinusLossesAndExpenses() {
        BigDecimal gross = ProfitMath.grossProfit(ProfitMath.netRevenue(m("100000.00"), m("0.00")), m("70000.00"));
        assertThat(ProfitMath.operatingProfit(gross, m("2000.00"), m("15000.00"))).isEqualByComparingTo("13000.00");
    }

    @Test
    void algorithmsExample_9_2() {
        BigDecimal net = ProfitMath.netRevenue(m("1200.00"), m("400.00"));
        BigDecimal gross = ProfitMath.grossProfit(net, m("575.00"));
        assertThat(gross).isEqualByComparingTo("225.00");
        assertThat(ProfitMath.operatingProfit(gross, m("115.00"), m("100.00"))).isEqualByComparingTo("10.00");
        assertThat(ProfitMath.marginPct(gross, net)).isEqualByComparingTo("28.13");
    }

    @Test
    void marginAndAverageCheckAreNotComputedWithoutRevenueOrSales() {
        assertThat(ProfitMath.marginPct(m("0.00"), m("0.00"))).isNull();
        assertThat(ProfitMath.averageCheck(m("0.00"), 0)).isNull();
        assertThat(ProfitMath.averageCheck(m("100.00"), 3)).isEqualByComparingTo("33.33");
        assertThat(ProfitMath.marginPct(m("-10.00"), m("40.00"))).isEqualByComparingTo("-25.00");
    }
}
