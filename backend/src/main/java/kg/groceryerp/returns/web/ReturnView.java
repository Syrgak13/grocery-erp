package kg.groceryerp.returns.web;

import static kg.groceryerp.returns.web.ReturnableView.money;
import static kg.groceryerp.returns.web.ReturnableView.qty;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.returns.application.ReturnService;
import kg.groceryerp.returns.domain.CustomerReturn;
import kg.groceryerp.returns.domain.ReturnItem;

/**
 * Возврат (API.md §5.8): себестоимость строк и документа — только в схеме OWNER (правило 7). Квитанция возврата
 * печатается из этого же ответа.
 */
@Schema(oneOf = {ReturnView.Owner.class, ReturnView.Staff.class})
public sealed interface ReturnView {

    @Schema(name = "ReturnPostedBy")
    record PostedBy(long id, String fullName) {
    }

    @Schema(name = "ReturnAllocationView")
    record Part(long batchId, Long batchNumber, @Schema(type = "string", example = "1.000") String quantity,
                @Schema(description = "Сразу списан как брак (BR-094)") boolean damaged) {
    }

    @Schema(name = "ReturnDamagedWriteOff")
    record DamagedWriteOff(long id, long number) {
    }

    @Schema(name = "ReturnStaffLine")
    record StaffLine(int lineNo, long saleItemId, long productId, String productName, String unit,
                     @Schema(type = "string", example = "1.000") String quantity, String condition,
                     @Schema(description = "Партия истекла — принят как брак, хотя выбран «годен» (FR-117)")
                     boolean forcedDamaged,
                     @Schema(type = "string", example = "33.33") String refundAmount, List<Part> parts) {
    }

    @Schema(name = "ReturnOwnerLine")
    record OwnerLine(int lineNo, long saleItemId, long productId, String productName, String unit,
                     @Schema(type = "string", example = "1.000") String quantity, String condition,
                     boolean forcedDamaged,
                     @Schema(type = "string", example = "33.33") String refundAmount, List<Part> parts,
                     @Schema(type = "string", example = "20.0000") String unitCost,
                     @Schema(type = "string", example = "20.00") String costAmount) {
    }

    @Schema(name = "ReturnStaffView")
    record Staff(long id, long number, long saleId, long saleNumber, LocalDate saleDate, Instant postedAt,
                 LocalDate businessDate, PostedBy postedBy, String refundMethod,
                 @Schema(type = "string", example = "33.33") String refundAmount, String reasonComment,
                 @Schema(nullable = true) DamagedWriteOff damagedWriteOff, List<StaffLine> lines) implements ReturnView {
    }

    @Schema(name = "ReturnOwnerView")
    record Owner(long id, long number, long saleId, long saleNumber, LocalDate saleDate, Instant postedAt,
                 LocalDate businessDate, PostedBy postedBy, String refundMethod,
                 @Schema(type = "string", example = "33.33") String refundAmount, String reasonComment,
                 @Schema(nullable = true) DamagedWriteOff damagedWriteOff, List<OwnerLine> lines,
                 @Schema(type = "string", example = "20.00") String costAmount) implements ReturnView {
    }

    static ReturnView of(CustomerReturn doc, boolean owner, ReturnService.Details d) {
        PostedBy postedBy = new PostedBy(doc.getPostedBy(), d.postedByName());
        DamagedWriteOff writeOff = d.writeOff() == null ? null : new DamagedWriteOff(d.writeOff().id(), d.writeOff().number());
        if (!owner) {
            return new Staff(doc.getId(), doc.getNumber(), doc.getSaleId(), d.saleNumber(), d.saleDate(), doc.getPostedAt(),
                    doc.getBusinessDate(), postedBy, doc.getRefundMethod(), money(doc.getRefundAmount()),
                    doc.getReasonComment(), writeOff,
                    doc.getItems().stream().map(i -> new StaffLine(i.getLineNo(), i.getSaleItemId(), i.getProductId(),
                            i.getProductName(), i.getUnit(), qty(i.getQuantity()), i.getCondition().name(),
                            i.isForcedDamaged(), money(i.getRefundAmount()), parts(i, d.batchNumbers()))).toList());
        }
        return new Owner(doc.getId(), doc.getNumber(), doc.getSaleId(), d.saleNumber(), d.saleDate(), doc.getPostedAt(),
                doc.getBusinessDate(), postedBy, doc.getRefundMethod(), money(doc.getRefundAmount()),
                doc.getReasonComment(), writeOff,
                doc.getItems().stream().map(i -> new OwnerLine(i.getLineNo(), i.getSaleItemId(), i.getProductId(),
                        i.getProductName(), i.getUnit(), qty(i.getQuantity()), i.getCondition().name(),
                        i.isForcedDamaged(), money(i.getRefundAmount()), parts(i, d.batchNumbers()),
                        i.getUnitCost().setScale(4).toPlainString(), money(i.getCostAmount()))).toList(),
                money(doc.getCostAmount()));
    }

    private static List<Part> parts(ReturnItem item, Map<Long, Long> numbers) {
        return item.getAllocations().stream().map(a -> new Part(a.getBatchId(), numbers.get(a.getBatchId()),
                qty(a.getQuantity()), a.isDamaged())).toList();
    }
}
