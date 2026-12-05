package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.purchases.application.PurchaseOrderService;

/** Запросы заказов поставщику. */
final class PurchaseOrderRequests {

    private PurchaseOrderRequests() {
    }

    /** {@code POST /purchase-orders} и {@code PUT /purchase-orders/{id}} (только DRAFT, нужна {@code version}). */
    @Schema(name = "PurchaseOrderRequest")
    record Draft(Long supplierId, LocalDate expectedDate, String comment, List<Line> lines, @Min(0) Long version) {

        PurchaseOrderService.Draft draft() {
            List<PurchaseOrderService.Draft.Line> converted = lines == null ? List.of() : lines.stream()
                    .map(l -> l == null ? null : new PurchaseOrderService.Draft.Line(l.productId(), l.quantity()))
                    .toList();
            return new PurchaseOrderService.Draft(supplierId, expectedDate, comment, converted);
        }
    }

    @Schema(name = "PurchaseOrderRequestLine")
    record Line(Long productId, @Schema(type = "string", example = "48") String quantity) {
    }

    /** {@code POST /purchase-orders/{id}/order} и {@code /reschedule}. */
    @Schema(name = "PurchaseOrderDateRequest")
    record ExpectedDate(LocalDate expectedDate) {
    }
}
