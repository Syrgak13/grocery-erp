package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.purchases.domain.Purchase;

/** Строка списка приёмок (P06). */
public record PurchaseListItem(long id, Long number, String status, String supplierName, String invoiceNumber,
                               LocalDate invoiceDate, @Schema(type = "string", example = "924.00") String totalAmount,
                               int lineCount, Instant createdAt, Instant postedAt) {

    static PurchaseListItem of(Purchase p, String supplierName) {
        return new PurchaseListItem(p.getId(), p.getNumber(), p.getStatus().name(), supplierName, p.getInvoiceNumber(),
                p.getInvoiceDate(), p.total().setScale(2).toPlainString(), p.getItems().size(), p.getCreatedAt(),
                p.getPostedAt());
    }
}
