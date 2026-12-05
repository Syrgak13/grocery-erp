package kg.groceryerp.purchases.application;

import java.time.LocalDate;
import java.util.List;

/** Черновик приёмки из запроса: числа строками, как в API (CLAUDE.md, правило 1). */
public record PurchaseDraft(Long supplierId, String invoiceNumber, LocalDate invoiceDate, List<Line> lines,
                            Long purchaseOrderId) {

    public record Line(Long productId, String quantity, String unitCost, LocalDate expiryDate, LocalDate productionDate) {
    }
}
