package kg.groceryerp.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockSelling.Demand;
import kg.groceryerp.inventory.api.StockSelling.Part;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SalePlannerTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-04");

    private static Batch batch(long id, long productId, String qty, String expiry) {
        Batch batch = Batch.received(1, id, productId, Batch.SOURCE_PURCHASE, 1,
                Instant.parse("2026-11-01T00:00:00Z").plusSeconds(id), expiry == null ? null : LocalDate.parse(expiry),
                null, new BigDecimal(qty), new BigDecimal("10.0000"));
        ReflectionTestUtils.setField(batch, "id", id);
        return batch;
    }

    private static Demand demand(int line, long productId, String qty, Long manual) {
        return new Demand(line, productId, new BigDecimal(qty), manual);
    }

    private static BusinessException error(Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            return e;
        }
        throw new AssertionError("ожидалась ошибка");
    }

    @Test
    void br030_fefoTakesEarliestExpiryFirstAndLinesShareStock() {
        var batches = List.of(batch(1, 10, "5", "2026-12-20"), batch(2, 10, "3", "2026-12-06"));
        var plan = SalePlanner.plan(List.of(demand(1, 10, "4", null), demand(2, 10, "2", null)), batches, TODAY, false,
                Map.of());
        assertThat(plan.get(0).parts()).extracting(Part::batchId, p -> p.quantity().toPlainString())
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2L, "3"), org.assertj.core.groups.Tuple.tuple(1L, "1"));
        assertThat(plan.get(1).parts()).extracting(Part::batchId).containsExactly(1L);
    }

    @Test
    void acBatch03_blockedBatchIsSkippedByFefoAndRejectedManually() {
        Batch blocked = batch(1, 10, "5", "2026-12-05");
        blocked.block(1, "вздутие", Instant.parse("2026-12-04T00:00:00Z"));
        var batches = List.of(blocked, batch(2, 10, "5", "2026-12-30"));
        var plan = SalePlanner.plan(List.of(demand(1, 10, "2", null)), batches, TODAY, false, Map.of());
        assertThat(plan.getFirst().parts()).extracting(Part::batchId).containsExactly(2L);
        assertThat(error(() -> SalePlanner.plan(List.of(demand(1, 10, "2", 1L)), batches, TODAY, false, Map.of())).code())
                .isEqualTo(ErrorCode.BATCH_BLOCKED);
    }

    @Test
    void br033_manualBatchFirstRestByFefo() {
        var batches = List.of(batch(1, 10, "5", "2026-12-06"), batch(2, 10, "2", "2026-12-30"));
        var plan = SalePlanner.plan(List.of(demand(1, 10, "4", 2L)), batches, TODAY, false, Map.of());
        assertThat(plan.getFirst().parts()).extracting(Part::batchId, Part::manual)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2L, true), org.assertj.core.groups.Tuple.tuple(1L, false));
    }

    @Test
    void acPos02_shortageReportsAvailableAndExpiredOnlyIsDistinct() {
        var batches = List.of(batch(1, 10, "2", "2026-12-30"), batch(2, 11, "4", "2026-12-01"));
        var shortage = error(() -> SalePlanner.plan(List.of(demand(1, 10, "3", null)), batches, TODAY, false, Map.of()));
        assertThat(shortage.code()).isEqualTo(ErrorCode.STOCK_INSUFFICIENT);
        assertThat(shortage.params()).containsEntry("available", "2");
        var expired = error(() -> SalePlanner.plan(List.of(demand(1, 11, "1", null)), batches, TODAY, false,
                Map.of(11L, "Кефир")));
        assertThat(expired.code()).isEqualTo(ErrorCode.EXPIRED_ONLY);
        assertThat(expired.params()).containsEntry("productName", "Кефир");
    }

    @Test
    void br032_expiryDayIsSellableUnlessStoreBlocksIt() {
        var batches = List.of(batch(1, 10, "2", "2026-12-04"));
        assertThat(SalePlanner.plan(List.of(demand(1, 10, "1", null)), batches, TODAY, false, Map.of())).hasSize(1);
        assertThat(error(() -> SalePlanner.plan(List.of(demand(1, 10, "1", null)), batches, TODAY, true, Map.of())).code())
                .isEqualTo(ErrorCode.EXPIRED_ONLY);
    }
}
