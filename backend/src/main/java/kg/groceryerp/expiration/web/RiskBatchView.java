package kg.groceryerp.expiration.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expiration.application.ExpiryService.Item;
import kg.groceryerp.expiration.domain.ExpiryAction;
import kg.groceryerp.expiration.domain.ExpiryGroup;
import kg.groceryerp.expiration.domain.RiskLevel;

/**
 * Партия в списках сроков и оценке риска (FR-141, FR-181–FR-185). Стоимости под риском и себестоимость — только
 * в схеме OWNER (FR-146, AC-RISK-06, правило 7).
 */
@Schema(oneOf = {RiskBatchView.Owner.class, RiskBatchView.Staff.class})
public sealed interface RiskBatchView {

    @Schema(name = "RiskProduct")
    record Product(long id, String name, String unit) {
    }

    /**
     * Объяснение расчёта (FR-185): {@code code} — EXPIRED, BLOCKED, NO_SALES, AT_RISK или NO_RISK; {@code params} —
     * числа строками: dailyDemand, periodDays, netSold, lowData, daysLeft, sellDays, qtyOnHand, expectedSold,
     * riskQty; у OWNER ещё avgCost и valueAtCost. Текст собирает интерфейс из ресурсов перевода.
     */
    @Schema(name = "RiskExplanation")
    record Explanation(String code, Map<String, String> params) {
    }

    @Schema(name = "RiskBatchStaff")
    record Staff(long batchId, long batchNumber, Product product, LocalDate expiryDate, int daysLeft, int sellDays,
                 @Schema(type = "string", example = "10.000") String qtyOnHand,
                 @Schema(type = "string", example = "6.000") String expectedSold,
                 @Schema(type = "string", example = "4.000") String riskQty,
                 RiskLevel level, @Schema(nullable = true) ExpiryGroup group, boolean blocked, boolean markedDown,
                 @Schema(type = "string", example = "1.5000") String dailyDemand, boolean lowData,
                 List<ExpiryAction> recommendedActions, Explanation explanation) implements RiskBatchView {
    }

    @Schema(name = "RiskBatchOwner")
    record Owner(long batchId, long batchNumber, Product product, LocalDate expiryDate, int daysLeft, int sellDays,
                 @Schema(type = "string", example = "10.000") String qtyOnHand,
                 @Schema(type = "string", example = "6.000") String expectedSold,
                 @Schema(type = "string", example = "4.000") String riskQty,
                 RiskLevel level, @Schema(nullable = true) ExpiryGroup group, boolean blocked, boolean markedDown,
                 @Schema(type = "string", example = "1.5000") String dailyDemand, boolean lowData,
                 List<ExpiryAction> recommendedActions, Explanation explanation,
                 @Schema(type = "string", example = "40.0000") String avgCost,
                 @Schema(type = "string", example = "55.00") String price,
                 @Schema(type = "string", example = "160.00") String valueAtCost,
                 @Schema(type = "string", example = "220.00") String valueAtRetail) implements RiskBatchView {
    }

    static RiskBatchView of(Item item, boolean owner) {
        return of(item, owner, item.recommended());
    }

    static RiskBatchView of(Item item, boolean owner, List<ExpiryAction> actions) {
        var risk = item.risk();
        var product = new Product(item.product().id(), item.product().name(), item.product().unit());
        Explanation explanation = explanation(item, owner);
        if (owner) {
            return new Owner(item.batch().batchId(), item.batch().batchNumber(), product, item.batch().expiryDate(),
                    risk.daysLeft(), risk.sellDays(), qty(risk.quantity()), qty(risk.expectedSold()), qty(risk.riskQty()),
                    risk.level(), risk.group(), risk.blocked(), item.batch().markdownPrice() != null,
                    item.demand().perDay().toPlainString(), item.demand().lowData(), actions, explanation,
                    item.avgCost().setScale(4, RoundingMode.HALF_UP).toPlainString(), money(item.price()),
                    money(item.valueAtCost()), money(item.valueAtRetail()));
        }
        return new Staff(item.batch().batchId(), item.batch().batchNumber(), product, item.batch().expiryDate(),
                risk.daysLeft(), risk.sellDays(), qty(risk.quantity()), qty(risk.expectedSold()), qty(risk.riskQty()),
                risk.level(), risk.group(), risk.blocked(), item.batch().markdownPrice() != null,
                item.demand().perDay().toPlainString(), item.demand().lowData(), actions, explanation);
    }

    private static Explanation explanation(Item item, boolean owner) {
        var risk = item.risk();
        var demand = item.demand();
        String code;
        if (risk.level() == RiskLevel.EXPIRED) {
            code = "EXPIRED";
        } else if (risk.blocked()) {
            code = "BLOCKED";
        } else if (demand.noSales()) {
            code = "NO_SALES";
        } else {
            code = risk.atRisk() ? "AT_RISK" : "NO_RISK";
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("dailyDemand", demand.perDay().toPlainString());
        params.put("periodDays", String.valueOf(demand.periodDays()));
        params.put("netSold", qty(demand.netSold()));
        params.put("lowData", String.valueOf(demand.lowData()));
        params.put("daysLeft", String.valueOf(risk.daysLeft()));
        params.put("sellDays", String.valueOf(risk.sellDays()));
        params.put("qtyOnHand", qty(risk.quantity()));
        params.put("expectedSold", qty(risk.expectedSold()));
        params.put("riskQty", qty(risk.riskQty()));
        if (owner) {
            params.put("avgCost", item.avgCost().setScale(4, RoundingMode.HALF_UP).toPlainString());
            params.put("valueAtCost", money(item.valueAtCost()));
        }
        return new Explanation(code, params);
    }

    static String qty(BigDecimal value) {
        return value.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
