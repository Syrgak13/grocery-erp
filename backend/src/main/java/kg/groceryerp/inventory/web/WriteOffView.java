package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.domain.WriteOff;
import kg.groceryerp.inventory.domain.WriteOffItem;

/** Списание: стоимость только у OWNER (FR-127, AC-WO-08) — отдельные схемы, а не скрытие на клиенте. */
@Schema(oneOf = {WriteOffView.Owner.class, WriteOffView.Staff.class})
public sealed interface WriteOffView {

    @Schema(name = "WriteOffStaffView")
    record Staff(long id, long number, String kind, String status, Long reversedWriteOffId, LocalDate businessDate,
                 Instant postedAt, Instant reversedAt, List<StaffLine> lines) implements WriteOffView {
    }

    @Schema(name = "WriteOffOwnerView")
    record Owner(long id, long number, String kind, String status, Long reversedWriteOffId, LocalDate businessDate,
                 Instant postedAt, Instant reversedAt,
                 @Schema(type = "string", example = "370.37") String totalCost,
                 List<OwnerLine> lines) implements WriteOffView {
    }

    @Schema(name = "WriteOffStaffLine")
    record StaffLine(int lineNo, long batchId, Long batchNumber, long productId, String productName, String unit,
                     @Schema(type = "string", example = "3.000") String quantity, String reason, String comment) {
    }

    @Schema(name = "WriteOffOwnerLine")
    record OwnerLine(int lineNo, long batchId, Long batchNumber, long productId, String productName, String unit,
                     @Schema(type = "string", example = "3.000") String quantity, String reason, String comment,
                     @Schema(type = "string", example = "123.4567") String unitCost,
                     @Schema(type = "string", example = "370.37") String costAmount) {
    }

    static WriteOffView of(WriteOff w, boolean owner, Map<Long, Long> batchNumbers) {
        if (owner) {
            List<OwnerLine> lines = w.getItems().stream().map(i -> new OwnerLine(i.getLineNo(), i.getBatchId(),
                    batchNumbers.get(i.getBatchId()), i.getProductId(), i.getProductName(), i.getUnit(), qty(i),
                    i.getReason().name(), i.getComment(), i.getUnitCost().setScale(4).toPlainString(),
                    i.getCostAmount().setScale(2).toPlainString())).toList();
            return new Owner(w.getId(), w.getNumber(), w.getKind().name(), w.getStatus().name(), w.getReversedWriteOffId(),
                    w.getBusinessDate(), w.getPostedAt(), w.getReversedAt(), w.getTotalCost().setScale(2).toPlainString(),
                    lines);
        }
        List<StaffLine> lines = w.getItems().stream().map(i -> new StaffLine(i.getLineNo(), i.getBatchId(),
                batchNumbers.get(i.getBatchId()), i.getProductId(), i.getProductName(), i.getUnit(), qty(i),
                i.getReason().name(), i.getComment())).toList();
        return new Staff(w.getId(), w.getNumber(), w.getKind().name(), w.getStatus().name(), w.getReversedWriteOffId(),
                w.getBusinessDate(), w.getPostedAt(), w.getReversedAt(), lines);
    }

    private static String qty(WriteOffItem i) {
        return i.getQuantity().setScale(3).toPlainString();
    }
}
