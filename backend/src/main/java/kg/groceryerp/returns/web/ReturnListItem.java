package kg.groceryerp.returns.web;

import static kg.groceryerp.returns.web.ReturnableView.money;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.returns.domain.CustomerReturn;
import kg.groceryerp.returns.domain.ReturnCondition;

/** Строка истории возвратов; себестоимость — только в схеме OWNER (правило 7). */
@Schema(oneOf = {ReturnListItem.Owner.class, ReturnListItem.Staff.class})
public sealed interface ReturnListItem {

    @Schema(name = "ReturnStaffListItem")
    record Staff(long id, long number, long saleId, Long saleNumber, Instant postedAt, LocalDate businessDate,
                 ReturnView.PostedBy postedBy, String refundMethod, int lineCount,
                 @Schema(description = "Есть строки, принятые как брак") boolean hasDamaged,
                 @Schema(type = "string", example = "33.33") String refundAmount) implements ReturnListItem {
    }

    @Schema(name = "ReturnOwnerListItem")
    record Owner(long id, long number, long saleId, Long saleNumber, Instant postedAt, LocalDate businessDate,
                 ReturnView.PostedBy postedBy, String refundMethod, int lineCount, boolean hasDamaged,
                 @Schema(type = "string", example = "33.33") String refundAmount,
                 @Schema(type = "string", example = "20.00") String costAmount) implements ReturnListItem {
    }

    static ReturnListItem of(CustomerReturn doc, boolean owner, Long saleNumber, String postedByName) {
        var postedBy = new ReturnView.PostedBy(doc.getPostedBy(), postedByName);
        boolean damaged = doc.getItems().stream()
                .anyMatch(i -> i.getCondition() == ReturnCondition.DAMAGED || i.isForcedDamaged());
        if (owner) {
            return new Owner(doc.getId(), doc.getNumber(), doc.getSaleId(), saleNumber, doc.getPostedAt(),
                    doc.getBusinessDate(), postedBy, doc.getRefundMethod(), doc.getItems().size(), damaged,
                    money(doc.getRefundAmount()), money(doc.getCostAmount()));
        }
        return new Staff(doc.getId(), doc.getNumber(), doc.getSaleId(), saleNumber, doc.getPostedAt(),
                doc.getBusinessDate(), postedBy, doc.getRefundMethod(), doc.getItems().size(), damaged,
                money(doc.getRefundAmount()));
    }
}
