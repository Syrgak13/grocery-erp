package kg.groceryerp.replenishment.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.replenishment.application.ReplenishmentService;
import kg.groceryerp.replenishment.application.ReplenishmentService.Recommendation;
import kg.groceryerp.replenishment.domain.ReplenishmentFlag;

/** Ответы пополнения (API.md §5.10). Только OWNER: здесь нет денег, но есть закупочные решения (ROLE_PERMISSIONS M20). */
final class ReplenishmentViews {

    private ReplenishmentViews() {
    }

    @Schema(name = "ReplenishmentProductRef")
    record Product(long id, int code, String name, String unit) {
    }

    @Schema(name = "ReplenishmentSupplierRef")
    record Supplier(long id, String name) {
    }

    @Schema(name = "ReplenishmentExplanation")
    record Explanation(String code, Map<String, Object> params) {
    }

    @Schema(name = "ReplenishmentRecommendation")
    record Item(Product product, Supplier supplier, String supplierSource, boolean recommended,
                @Schema(type = "string", example = "48.000") String quantity, boolean urgent, boolean lowData,
                List<String> flags, Explanation explanation) {

        @SuppressWarnings("unchecked")
        static Item of(Recommendation r) {
            var p = r.product();
            Map<String, Object> explanation = ReplenishmentService.explanation(r);
            return new Item(new Product(p.id(), p.code(), p.name(), p.unit()),
                    r.supplier() == null ? null : new Supplier(r.supplier().id(), r.supplier().name()),
                    r.supplierSource().name(), r.result().recommended(), r.result().result().toPlainString(),
                    r.result().urgent(), r.result().flags().contains(ReplenishmentFlag.LOW_DATA),
                    r.result().flags().stream().map(Enum::name).toList(),
                    new Explanation((String) explanation.get("code"), (Map<String, Object>) explanation.get("params")));
        }
    }

    /** Группа по поставщику (FR-193); {@code supplier = null} — «Без поставщика» (AC-REPL-10). */
    @Schema(name = "ReplenishmentGroup")
    record Group(Supplier supplier, List<Item> items) {
    }

    @Schema(name = "ReplenishmentRecommendations")
    record Recommendations(LocalDate today, int total, int urgent, List<Group> groups) {
    }

    @Schema(name = "ReplenishmentSummary")
    record Summary(LocalDate today, int recommendations, int urgent, int expectedToday, int overdueOrders) {
    }

    @Schema(name = "ReplenishmentOrderCreated")
    record OrderCreated(long orderId) {
    }

    @Schema(name = "ProductReplenishmentDefaults")
    record Defaults(int leadTimeDays, int orderCycleDays, int safetyDays) {
    }

    @Schema(name = "ProductSupplierLink")
    record SupplierLink(long supplierId, String name, boolean active, Integer leadTimeDays,
                        Integer supplierLeadTimeDays,
                        @Schema(type = "string", nullable = true, example = "38.5000") String lastPurchasePrice,
                        Instant lastPurchaseAt) {
    }

    @Schema(name = "ProductReplenishmentView")
    record Settings(long productId, String unit, boolean trackExpiry, Integer shelfLifeDays, Long preferredSupplierId,
                    Integer safetyDays,
                    @Schema(type = "string", nullable = true, example = "12.000") String orderMultiple,
                    @Schema(type = "string", nullable = true, example = "24.000") String minOrderQty,
                    Defaults defaults, List<SupplierLink> suppliers) {
    }
}
