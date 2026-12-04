package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.inventory.domain.Batch;

/** Партия: закупочная цена ({@code unitCost}) только у OWNER (AC-BATCH-06). */
@Schema(oneOf = {BatchView.Owner.class, BatchView.Staff.class})
public sealed interface BatchView {

    @Schema(name = "BatchStaffView")
    record Staff(long id, long number, long productId, String sourceType, long sourceId, Instant receivedAt,
                 LocalDate expiryDate, LocalDate productionDate,
                 @Schema(type = "string", example = "24.000") String initialQty,
                 @Schema(type = "string", example = "20.000") String qtyOnHand,
                 String status, boolean expired,
                 @Schema(type = "string", example = "30.00", nullable = true) String markdownPrice) implements BatchView {
    }

    @Schema(name = "BatchOwnerView")
    record Owner(long id, long number, long productId, String sourceType, long sourceId, Instant receivedAt,
                 LocalDate expiryDate, LocalDate productionDate,
                 @Schema(type = "string", example = "24.000") String initialQty,
                 @Schema(type = "string", example = "20.000") String qtyOnHand,
                 String status, boolean expired,
                 @Schema(type = "string", example = "30.00", nullable = true) String markdownPrice,
                 @Schema(type = "string", example = "38.5000") String unitCost) implements BatchView {
    }

    static BatchView of(Batch b, boolean owner, LocalDate today) {
        boolean expired = b.isExpiredOn(today);
        String initial = b.getInitialQty().setScale(3).toPlainString();
        String onHand = b.getQtyOnHand().setScale(3).toPlainString();
        String markdown = b.getMarkdownPrice() == null ? null : b.getMarkdownPrice().setScale(2).toPlainString();
        return owner
                ? new Owner(b.getId(), b.getNumber(), b.getProductId(), b.getSourceType(), b.getSourceId(),
                        b.getReceivedAt(), b.getExpiryDate(), b.getProductionDate(), initial, onHand, b.getStatus().name(),
                        expired, markdown, b.getUnitCost().setScale(4).toPlainString())
                : new Staff(b.getId(), b.getNumber(), b.getProductId(), b.getSourceType(), b.getSourceId(),
                        b.getReceivedAt(), b.getExpiryDate(), b.getProductionDate(), initial, onHand, b.getStatus().name(),
                        expired, markdown);
    }
}
