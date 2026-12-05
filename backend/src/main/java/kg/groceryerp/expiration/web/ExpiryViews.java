package kg.groceryerp.expiration.web;

import static kg.groceryerp.expiration.web.RiskBatchView.money;
import static kg.groceryerp.expiration.web.RiskBatchView.qty;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expiration.application.ExpiryService;
import kg.groceryerp.expiration.domain.ExpiryAction;
import kg.groceryerp.expiration.domain.ExpiryGroup;
import kg.groceryerp.expiration.domain.RiskLevel;
import kg.groceryerp.expiration.domain.ActionMark;

/** Ответы маршрутов {@code /expiry} (API.md §5.9). */
final class ExpiryViews {

    private ExpiryViews() {
    }

    @Schema(name = "ExpiryThresholds")
    record Thresholds(int t1Days, int t2Days, int t3Days, int windowDays, boolean blockOnExpiryDay) {

        static Thresholds of(kg.groceryerp.expiration.domain.RiskRules rules) {
            return new Thresholds(rules.t1Days(), rules.t2Days(), rules.t3Days(), rules.windowDays(),
                    rules.blockOnExpiryDay());
        }
    }

    @Schema(name = "ExpiryGroupView")
    record Group(ExpiryGroup group, List<RiskBatchView> batches) {
    }

    /** Списки сроков (FR-141): только непустые группы, по порядку EXPIRED, TODAY, CRITICAL, HIGH, MEDIUM. */
    @Schema(name = "ExpiryListsResponse")
    record Lists(LocalDate today, Thresholds thresholds, List<Group> groups) {
    }

    @Schema(name = "RiskResponse")
    record Risk(LocalDate today, Thresholds thresholds, List<RiskBatchView> batches) {
    }

    @Schema(name = "RiskLevelTotal")
    record LevelTotal(RiskLevel level, int batchCount,
                      @Schema(type = "string", example = "160.00") String valueAtCost,
                      @Schema(type = "string", example = "220.00") String valueAtRetail) {
    }

    /** Для панели OWNER (FR-172): сумма под риском без LOW, число истёкших партий и истекающих сегодня. */
    @Schema(name = "RiskSummaryResponse")
    record Summary(LocalDate today, List<LevelTotal> levels,
                   @Schema(type = "string", example = "480.00") String atRiskValueAtCost, int expiredBatchCount,
                   int todayBatchCount) {

        static Summary of(ExpiryService.Summary summary) {
            return new Summary(summary.today(), summary.levels().stream()
                    .map(l -> new LevelTotal(l.level(), l.batchCount(), money(l.valueAtCost()), money(l.valueAtRetail())))
                    .toList(), money(summary.atRiskValueAtCost()), summary.expiredBatchCount(), summary.todayBatchCount());
        }
    }

    @Schema(name = "ExpiryActionUser")
    record DoneBy(long id, String fullName) {
    }

    @Schema(name = "ExpiryActionDone")
    record Done(long id, long batchId, ExpiryAction action, RiskLevel levelAtAction, Instant doneAt, DoneBy doneBy,
                @Schema(nullable = true) String linkedDocType, @Schema(nullable = true) Long linkedDocId,
                @Schema(nullable = true) String comment) {

        static Done of(ActionMark mark, Map<Long, String> names) {
            return new Done(mark.id(), mark.batchId(), mark.action(), mark.levelAtAction(), mark.doneAt(),
                    new DoneBy(mark.doneBy(), names.get(mark.doneBy())), mark.linkedDocType(), mark.linkedDocId(),
                    mark.comment());
        }
    }

    @Schema(name = "ExpiryActionItem")
    record ActionItem(RiskBatchView batch, List<ExpiryAction> availableActions, List<Done> done) {
    }

    @Schema(name = "ExpiryActionsResponse")
    record Actions(LocalDate today, List<ActionItem> items) {
    }

    @Schema(name = "SavedRow")
    record SavedRow(long batchId, long batchNumber, long productId, String productName, String unit, RiskLevel level,
                    LocalDate eventDate,
                    @Schema(type = "string", example = "4.000") String riskQtyAtEvent,
                    @Schema(type = "string", example = "5.000") String soldAfter,
                    @Schema(type = "string", example = "4.000") String counted,
                    @Schema(type = "string", example = "160.00") String saved) {
    }

    /** «Сохранено от просрочки» (FR-186): оценка с открытой формулой, интерфейс подписывает её как оценку. */
    @Schema(name = "SavedResponse")
    record Saved(LocalDate from, LocalDate to, @Schema(type = "string", example = "160.00") String total,
                 List<SavedRow> rows) {

        static Saved of(ExpiryService.SavedReport report) {
            return new Saved(report.period().from(), report.period().to(), money(report.total()), report.rows().stream()
                    .map(r -> new SavedRow(r.batchId(), r.batchNumber(), r.productId(), r.productName(), r.unit(),
                            r.level(), r.eventDate(), qty(r.riskQtyAtEvent()), qty(r.soldAfter()), qty(r.counted()),
                            money(r.saved())))
                    .toList());
        }
    }

    @Schema(name = "RecalculateResponse")
    record Recalculated(Instant recalculatedAt, int newEvents) {
    }
}
