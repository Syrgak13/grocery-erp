package kg.groceryerp.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** Списание: AC-WO-01, 02, 04, 05, 07; BR-101–BR-105; блокировка партии FR-063. */
class WriteOffRulesTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-04");

    private static Batch batch(String qty, LocalDate expiry) {
        return Batch.received(1, 1, 1, Batch.SOURCE_PURCHASE, 1, Instant.parse("2026-11-01T00:00:00Z"), expiry, null,
                new BigDecimal(qty), new BigDecimal("10.0000"));
    }

    private static ErrorCode code(Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            return e.code();
        }
        return null;
    }

    @Test
    void AC_WO_01_moreThanBatchHoldsIsStockInsufficient() {
        assertThatThrownBy(() -> WriteOffRules.requireAvailable(new BigDecimal("2.000"), new BigDecimal("1.500"), "lines[0]."))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.STOCK_INSUFFICIENT);
                    assertThat(e.field()).isEqualTo("lines[0].quantity");
                    assertThat(e.params()).containsEntry("available", "1.500");
                });
        WriteOffRules.requireAvailable(new BigDecimal("1.500"), new BigDecimal("1.500"), "");
    }

    @Test
    void AC_WO_02_costIsQuantityTimesAverageRounded() {
        assertThat(WeightedAverageCost.amount(new BigDecimal("3"), new BigDecimal("123.4567"))).isEqualByComparingTo("370.37");
    }

    @Test
    void AC_WO_04_otherAndShortageNeedComment() {
        assertThat(code(() -> WriteOffRules.requireReasonAndComment(WriteOffReason.OTHER, null, "")))
                .isEqualTo(ErrorCode.COMMENT_REQUIRED);
        assertThat(code(() -> WriteOffRules.requireReasonAndComment(WriteOffReason.SHORTAGE, "  ab ", "")))
                .isEqualTo(ErrorCode.COMMENT_REQUIRED);
        assertThat(WriteOffRules.requireReasonAndComment(WriteOffReason.OTHER, " мыши ", "")).isEqualTo("мыши");
        assertThat(WriteOffRules.requireReasonAndComment(WriteOffReason.DAMAGED, "  ", "")).isNull();
        assertThat(code(() -> WriteOffRules.requireReasonAndComment(null, null, ""))).isEqualTo(ErrorCode.REASON_REQUIRED);
        // RETURN_DAMAGED создаёт только система при возврате
        assertThat(code(() -> WriteOffRules.requireReasonAndComment(WriteOffReason.RETURN_DAMAGED, null, "")))
                .isEqualTo(ErrorCode.VALIDATION_RANGE);
        assertThat(code(() -> WriteOffRules.requireReasonAndComment(WriteOffReason.DAMAGED, "x".repeat(501), "")))
                .isEqualTo(ErrorCode.VALIDATION_RANGE);
    }

    @Test
    void AC_WO_05_expiredReasonOnlyForExpiredBatch() {
        assertThat(code(() -> WriteOffRules.requireExpiredForReason(WriteOffReason.EXPIRED, batch("5", TODAY), TODAY, "")))
                .isEqualTo(ErrorCode.REASON_EXPIRED_NOT_EXPIRED);
        assertThat(code(() -> WriteOffRules.requireExpiredForReason(WriteOffReason.EXPIRED, batch("5", null), TODAY, "")))
                .isEqualTo(ErrorCode.REASON_EXPIRED_NOT_EXPIRED);
        WriteOffRules.requireExpiredForReason(WriteOffReason.EXPIRED, batch("5", TODAY.minusDays(1)), TODAY, "");
        // BR-103: истёкшую партию можно списать с любой причиной
        WriteOffRules.requireExpiredForReason(WriteOffReason.DAMAGED, batch("5", TODAY.minusDays(1)), TODAY, "");
    }

    @Test
    void AC_WO_07_reversalRestoresBatchAndRecalculatesAverageWithDocumentCost() {
        // Было 10 шт по 40; списали 4 по 40 → 6 шт, средняя 40. Потом приход 6 по 50 → средняя 45.
        // Сторно 4 шт по себестоимости из документа (40): (12 × 45 + 4 × 40) / 16 = 43,75
        assertThat(WeightedAverageCost.afterReceipt(new BigDecimal("12"), new BigDecimal("45.0000"), new BigDecimal("4"),
                new BigDecimal("40.0000"))).isEqualByComparingTo("43.7500");
        Batch batch = batch("4", null);
        batch.issue(new BigDecimal("4"));
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        batch.restore(new BigDecimal("4"));
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.ACTIVE);
        assertThat(batch.getQtyOnHand()).isEqualByComparingTo("4");
    }

    @Test
    void FR_063_blockAndUnblock() {
        Batch batch = batch("3", null);
        batch.block(7, "Подозрение на брак", Instant.parse("2026-12-04T05:00:00Z"));
        assertThat(batch.isBlocked()).isTrue();
        // Заблокированную можно списать; закончившись, она остаётся заблокированной до снятия
        batch.issue(new BigDecimal("3"));
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.BLOCKED);
        batch.unblock();
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        assertThat(code(() -> batch.block(7, null, Instant.now()))).isEqualTo(ErrorCode.BATCH_DEPLETED);
    }
}
