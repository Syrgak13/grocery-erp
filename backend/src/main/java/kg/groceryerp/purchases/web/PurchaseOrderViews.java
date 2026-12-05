package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.purchases.domain.PurchaseOrder;
import kg.groceryerp.purchases.domain.PurchaseOrderItem;

/** Ответы маршрутов заказов поставщику (API.md §5.5). Денег в заказе нет: цены живут в приёмке. */
final class PurchaseOrderViews {

    private PurchaseOrderViews() {
    }

    @Schema(name = "PurchaseOrderSupplier")
    record Supplier(long id, String name) {
    }

    @Schema(name = "PurchaseOrderLineView")
    record Line(long id, int lineNo, long productId, String productName, String unit,
                @Schema(type = "string", example = "48.000") String orderedQty,
                @Schema(type = "string", example = "0.000") String receivedQty,
                @Schema(type = "string", example = "0.000") String cancelledQty,
                @Schema(type = "string", example = "48.000") String expectedQty,
                @Schema(type = "string", nullable = true, example = "48.000") String recommendedQty,
                @Schema(description = "Снимок объяснения рекомендации (FR-194), как в /replenishment", nullable = true)
                Map<String, Object> explanation) {
    }

    @Schema(name = "PurchaseOrderView")
    record Order(long id, long number, String status, Supplier supplier, LocalDate expectedDate, int overdueDays,
                 String comment, List<Line> lines, Instant createdAt, Instant orderedAt, Instant closedAt,
                 long version) {
    }

    @Schema(name = "PurchaseOrderListItem")
    record ListItem(long id, long number, String status, Supplier supplier, LocalDate expectedDate, int overdueDays,
                    int lineCount, Instant createdAt) {
    }

    @Schema(name = "ExpectedDelivery")
    record Expected(long orderId, long number, String status, Supplier supplier, LocalDate expectedDate,
                    int overdueDays,
                    @Schema(description = "Просрочка больше настройки магазина: заказ не учитывается в пополнении (BR-152)")
                    boolean ignored,
                    List<ExpectedLine> lines) {
    }

    @Schema(name = "ExpectedDeliveryLine")
    record ExpectedLine(long productId, String productName, String unit,
                        @Schema(type = "string", example = "40.000") String expectedQty) {
    }

    @Schema(name = "ExpectedDeliveries")
    record ExpectedList(LocalDate today, List<Expected> items) {
    }

    /** Строки для формы приёмки по заказу (FR-058); {@code unitCost} — последняя цена пары, только OWNER. */
    @Schema(name = "ReceiptTemplate")
    record ReceiptTemplate(long orderId, long number, Supplier supplier, List<ReceiptLine> lines) {
    }

    @Schema(name = "ReceiptTemplateLine")
    record ReceiptLine(long productId, String productName, String unit, boolean trackExpiry,
                       @Schema(type = "string", example = "40.000") String quantity,
                       @Schema(type = "string", nullable = true, example = "38.5000") String unitCost) {
    }

    static String qty(BigDecimal value) {
        return value.setScale(3, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    static Line line(PurchaseOrderItem item, ProductSnapshot product, Map<String, Object> explanation) {
        return new Line(item.getId(), item.getLineNo(), item.getProductId(), product == null ? null : product.name(),
                product == null ? null : product.unit(), qty(item.getOrderedQty()), qty(item.getReceivedQty()),
                qty(item.getCancelledQty()), qty(item.remaining()),
                item.getRecommendedQty() == null ? null : qty(item.getRecommendedQty()), explanation);
    }

    static ListItem listItem(PurchaseOrder order, String supplierName, LocalDate today) {
        return new ListItem(order.getId(), order.getNumber(), order.getStatus().name(),
                new Supplier(order.getSupplierId(), supplierName), order.getExpectedDate(), order.overdueDays(today),
                order.getItems().size(), order.getCreatedAt());
    }
}
