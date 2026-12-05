package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.purchases.application.PurchaseDraft;

/** {@code POST /purchases} и {@code PUT /purchases/{id}} (API.md §5.5); для изменения нужна {@code version}. */
public record PurchaseRequest(Long supplierId, String invoiceNumber, LocalDate invoiceDate, List<Line> lines,
                              @Min(0) Long version,
                              @Schema(description = "Заказ поставщику, по которому принимается товар (FR-058); только при создании")
                              Long purchaseOrderId) {

    @Schema(name = "PurchaseRequestLine")
    public record Line(Long productId,
                       @Schema(type = "string", example = "24") String quantity,
                       @Schema(type = "string", example = "38.50") String unitCost,
                       LocalDate expiryDate, LocalDate productionDate) {
    }

    PurchaseDraft draft() {
        List<PurchaseDraft.Line> converted = lines == null ? List.of() : lines.stream()
                .map(l -> l == null ? null : new PurchaseDraft.Line(l.productId(), l.quantity(), l.unitCost(),
                        l.expiryDate(), l.productionDate()))
                .toList();
        return new PurchaseDraft(supplierId, invoiceNumber, invoiceDate, converted, purchaseOrderId);
    }
}
