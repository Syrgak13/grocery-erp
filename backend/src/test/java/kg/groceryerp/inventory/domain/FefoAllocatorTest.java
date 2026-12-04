package kg.groceryerp.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.inventory.domain.FefoAllocator.Allocation;
import kg.groceryerp.inventory.domain.FefoAllocator.Candidate;
import org.junit.jupiter.api.Test;

/** FEFO: ALGORITHMS §3, BR-030, BR-031, BR-063; AC-ADJ-06 и порядок заблокированных партий (D-058). */
class FefoAllocatorTest {

    private static final Instant T0 = Instant.parse("2026-11-01T04:00:00Z");

    private static Candidate batch(long id, String expiry, String qty, int receivedDay, boolean blocked) {
        return new Candidate(id, expiry == null ? null : LocalDate.parse(expiry), T0.plusSeconds(86_400L * receivedDay),
                new BigDecimal(qty), blocked);
    }

    @Test
    void AC_ADJ_06_shortageOfThreeTakesTwoFromNearestAndOneFromNext() {
        var plan = FefoAllocator.allocate(List.of(
                batch(2, "2026-12-02", "5", 0, false),
                batch(1, "2026-11-28", "2", 1, false)), new BigDecimal("3")).orElseThrow();
        assertThat(plan).containsExactly(new Allocation(1, new BigDecimal("2")), new Allocation(2, new BigDecimal("1")));
    }

    @Test
    void BR_030_noExpiryGoesLastAndEqualExpiryByReceiptThenId() {
        var plan = FefoAllocator.allocate(List.of(
                batch(5, null, "10", 0, false),
                batch(4, "2026-12-10", "1", 3, false),
                batch(3, "2026-12-10", "1", 2, false),
                batch(6, "2026-12-10", "1", 2, false)), new BigDecimal("4")).orElseThrow();
        assertThat(plan).extracting(Allocation::batchId).containsExactly(3L, 6L, 4L, 5L);
    }

    @Test
    void blockedBatchesAreUsedLastForShortage() {
        var plan = FefoAllocator.allocate(List.of(
                batch(1, "2026-11-20", "2", 0, true),
                batch(2, "2026-12-20", "2", 0, false)), new BigDecimal("3")).orElseThrow();
        assertThat(plan).containsExactly(new Allocation(2, new BigDecimal("2")), new Allocation(1, new BigDecimal("1")));
    }

    @Test
    void BR_063_weightedPartsSumExactlyAndEmptyBatchesSkipped() {
        var plan = FefoAllocator.allocate(List.of(
                batch(1, "2026-11-20", "0.000", 0, false),
                batch(2, "2026-11-21", "0.350", 0, false),
                batch(3, "2026-11-22", "2.000", 0, false)), new BigDecimal("1.234")).orElseThrow();
        assertThat(plan).extracting(Allocation::batchId).containsExactly(2L, 3L);
        assertThat(plan.stream().map(Allocation::quantity).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("1.234");
    }

    @Test
    void insufficientStockGivesEmptyPlan() {
        assertThat(FefoAllocator.allocate(List.of(batch(1, null, "1", 0, false)), new BigDecimal("2"))).isEmpty();
    }
}
