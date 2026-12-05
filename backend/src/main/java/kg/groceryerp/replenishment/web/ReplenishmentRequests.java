package kg.groceryerp.replenishment.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.replenishment.application.ProductReplenishmentService;
import kg.groceryerp.replenishment.application.ReplenishmentService;

/** Запросы пополнения. */
final class ReplenishmentRequests {

    private ReplenishmentRequests() {
    }

    /**
     * {@code POST /replenishment/orders} (FR-194, FR-195): количество может отличаться от рекомендации; рекомендацию
     * и объяснение для строки сервер считает сам.
     */
    @Schema(name = "ReplenishmentOrderRequest")
    record Order(Long supplierId, LocalDate expectedDate, List<Line> lines) {

        List<ReplenishmentService.OrderLineInput> input() {
            return lines == null ? List.of() : lines.stream()
                    .map(l -> l == null ? null : new ReplenishmentService.OrderLineInput(l.productId(), l.quantity()))
                    .toList();
        }
    }

    @Schema(name = "ReplenishmentOrderLine")
    record Line(Long productId, @Schema(type = "string", example = "36") String quantity) {
    }

    /** {@code PUT /products/{id}/replenishment} (FR-028, FR-044). Пустое поле — значение магазина. */
    @Schema(name = "ProductReplenishmentRequest")
    record Settings(Long preferredSupplierId, Integer safetyDays,
                    @Schema(type = "string", nullable = true, example = "12") String orderMultiple,
                    @Schema(type = "string", nullable = true, example = "24") String minOrderQty,
                    List<SupplierLead> suppliers) {

        ProductReplenishmentService.Update update() {
            return new ProductReplenishmentService.Update(preferredSupplierId, safetyDays, orderMultiple, minOrderQty,
                    suppliers == null ? List.of() : suppliers.stream()
                            .map(s -> s == null ? null
                                    : new ProductReplenishmentService.Update.SupplierLead(s.supplierId(), s.leadTimeDays()))
                            .toList());
        }
    }

    @Schema(name = "ProductSupplierLead")
    record SupplierLead(Long supplierId, Integer leadTimeDays) {
    }
}
