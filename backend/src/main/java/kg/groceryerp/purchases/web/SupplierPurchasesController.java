package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.purchases.application.PurchaseService;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * История закупок у поставщика (FR-045) и неоплаченное (FR-046). Маршрут под {@code /suppliers}, но данные —
 * приёмки, поэтому контроллер в модуле {@code purchases} (модуль поставщиков не зависит от закупок).
 */
@RestController
@Tag(name = "Закупки")
class SupplierPurchasesController {

    private final PurchaseService purchases;

    SupplierPurchasesController(PurchaseService purchases) {
        this.purchases = purchases;
    }

    @Schema(name = "SupplierPurchaseRow")
    record Row(long id, long number, LocalDate businessDate, String invoiceNumber, LocalDate invoiceDate,
               @Schema(type = "string", example = "924.00") String totalAmount, String paymentStatus, Instant paidAt) {
    }

    @Schema(name = "SupplierPurchaseHistory")
    record History(long supplierId, String supplierName, LocalDate from, LocalDate to, List<Row> purchases,
                   @Schema(type = "string", example = "3500.00") String total,
                   @Schema(type = "string", example = "1500.00", description = "Неоплачено за всё время") String unpaidTotal,
                   int unpaidCount) {
    }

    @GetMapping("/api/v1/suppliers/{id}/purchases")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Проведённые приёмки поставщика за период и неоплаченное (FR-045, FR-046)")
    History history(CurrentUser user, @PathVariable long id, @RequestParam(required = false) LocalDate from,
                    @RequestParam(required = false) LocalDate to) {
        var h = purchases.supplierHistory(user, id, from, to);
        var rows = h.purchases().stream().map(p -> new Row(p.getId(), p.getNumber(), p.getBusinessDate(),
                p.getInvoiceNumber(), p.getInvoiceDate(), p.total().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                p.getPaymentStatus().name(), p.getPaidAt())).toList();
        return new History(h.supplierId(), h.supplierName(), h.period().from(), h.period().to(), rows,
                h.total().setScale(2, RoundingMode.HALF_UP).toPlainString(), h.unpaidTotal().setScale(2, RoundingMode.HALF_UP).toPlainString(), h.unpaidCount());
    }
}
