package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.inventory.domain.StockMovement;

/** Движение: стоимости только у OWNER (FR-074, AC-INV-03). */
@Schema(oneOf = {MovementView.Owner.class, MovementView.Staff.class})
public sealed interface MovementView {

    @Schema(name = "MovementStaffView")
    record Staff(long id, Instant createdAt, LocalDate businessDate, String type, long productId, String productName,
                 long batchId, Long batchNumber, @Schema(type = "string", example = "-3.000") String qtyDelta,
                 @Schema(type = "string", example = "21.000") String qtyAfterProduct, String docType, long docId)
            implements MovementView {
    }

    @Schema(name = "MovementOwnerView")
    record Owner(long id, Instant createdAt, LocalDate businessDate, String type, long productId, String productName,
                 long batchId, Long batchNumber, @Schema(type = "string", example = "-3.000") String qtyDelta,
                 @Schema(type = "string", example = "21.000") String qtyAfterProduct, String docType, long docId,
                 @Schema(type = "string", example = "57.5000") String unitCost,
                 @Schema(type = "string", example = "-172.50") String costAmount,
                 @Schema(type = "string", example = "57.5000") String avgCostAfter) implements MovementView {
    }

    static MovementView of(StockMovement m, boolean owner, String productName, Long batchNumber) {
        String qty = m.getQtyDelta().setScale(3).toPlainString();
        String after = m.getQtyAfterProduct().setScale(3).toPlainString();
        return owner
                ? new Owner(m.getId(), m.getCreatedAt(), m.getBusinessDate(), m.getType().name(), m.getProductId(),
                        productName, m.getBatchId(), batchNumber, qty, after, m.getDocType(), m.getDocId(),
                        m.getUnitCost().setScale(4).toPlainString(), m.getCostAmount().setScale(2).toPlainString(),
                        m.getAvgCostAfter().setScale(4).toPlainString())
                : new Staff(m.getId(), m.getCreatedAt(), m.getBusinessDate(), m.getType().name(), m.getProductId(),
                        productName, m.getBatchId(), batchNumber, qty, after, m.getDocType(), m.getDocId());
    }
}
