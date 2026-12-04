package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Результат сверки (FR-075): номер партии и разница — чтобы OWNER нашёл расхождение (AC-INV-04). */
public record ReconciliationView(long id, String trigger, Instant startedAt, Instant finishedAt, int issueCount,
                                 List<Issue> issues) {

    @Schema(name = "ReconciliationIssue")
    public record Issue(String kind, long productId, String productName, Long batchId, Long batchNumber,
                        @Schema(type = "string", example = "12.000") String expected,
                        @Schema(type = "string", example = "11.000") String actual,
                        @Schema(type = "string", example = "-1.000") String difference) {
    }
}
