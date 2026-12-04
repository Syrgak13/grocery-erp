package kg.groceryerp.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Выбор партий для возврата: обратный FEFO (D-035) и принудительный брак истёкшей партии (BR-094, FR-117). */
class ReturnPlannerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    private static ReturnPlanner.Source source(long id, LocalDate expiry, String returnable) {
        return new ReturnPlanner.Source(id, 100 + id, expiry, expiry != null && expiry.isBefore(TODAY),
                new BigDecimal(returnable));
    }

    @Test
    void D_035_latestExpiryIsFilledFirst() {
        var early = source(1, TODAY.plusDays(2), "2.000");
        var late = source(2, TODAY.plusDays(20), "1.000");
        var plan = ReturnPlanner.plan(List.of(early, late), new BigDecimal("2.000"), ReturnCondition.SALEABLE);
        assertThat(plan).extracting(ReturnPlanner.Planned::batchId).containsExactly(102L, 101L);
        assertThat(plan).extracting(ReturnPlanner.Planned::quantity)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("1"), new BigDecimal("1"));
        assertThat(plan).noneMatch(ReturnPlanner.Planned::damaged);
    }

    @Test
    void alreadyReturnedPartIsSkipped() {
        var late = source(2, TODAY.plusDays(20), "0.000");
        var early = source(1, TODAY.plusDays(2), "2.000");
        var plan = ReturnPlanner.plan(List.of(early, late), new BigDecimal("1.000"), ReturnCondition.SALEABLE);
        assertThat(plan).extracting(ReturnPlanner.Planned::batchId).containsExactly(101L);
    }

    @Test
    void AC_RET_07_expiredBatchMakesSaleablePartDamagedAndForced() {
        var expired = source(1, TODAY.minusDays(1), "2.000");
        var fresh = source(2, TODAY.plusDays(5), "1.000");
        var plan = ReturnPlanner.plan(List.of(expired, fresh), new BigDecimal("3.000"), ReturnCondition.SALEABLE);
        assertThat(plan).hasSize(2);
        assertThat(plan.get(0).batchId()).isEqualTo(102L);
        assertThat(plan.get(0).damaged()).isFalse();
        assertThat(plan.get(1).batchId()).isEqualTo(101L);
        assertThat(plan.get(1).damaged()).isTrue();
        assertThat(plan.get(1).forced()).isTrue();
        assertThat(ReturnPlanner.saleableLimit(List.of(expired, fresh))).isEqualByComparingTo("1");
    }

    @Test
    void damagedChoiceIsNotForced() {
        var fresh = source(1, TODAY.plusDays(5), "1.000");
        var plan = ReturnPlanner.plan(List.of(fresh), BigDecimal.ONE, ReturnCondition.DAMAGED);
        assertThat(plan.get(0).damaged()).isTrue();
        assertThat(plan.get(0).forced()).isFalse();
    }

    @Test
    void productWithoutExpiryNeverForcesDamage() {
        var noExpiry = source(1, null, "5.000");
        var plan = ReturnPlanner.plan(List.of(noExpiry), new BigDecimal("5.000"), ReturnCondition.SALEABLE);
        assertThat(plan.get(0).damaged()).isFalse();
    }

    @Test
    void moreThanReturnableIsAProgrammingError() {
        assertThatThrownBy(() -> ReturnPlanner.plan(List.of(source(1, null, "1.000")), new BigDecimal("2"),
                ReturnCondition.SALEABLE)).isInstanceOf(IllegalArgumentException.class);
    }
}
