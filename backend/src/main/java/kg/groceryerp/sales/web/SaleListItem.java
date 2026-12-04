package kg.groceryerp.sales.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.sales.domain.Sale;

/** Строка истории продаж (FR-099); валовая прибыль — только в схеме OWNER (правило 7). */
@Schema(oneOf = {SaleListItem.Owner.class, SaleListItem.Staff.class})
public sealed interface SaleListItem {

    @Schema(name = "SaleStaffListItem")
    record Staff(long id, long number, Instant postedAt, LocalDate businessDate, SaleView.Cashier cashier,
                 String paymentMethod, int lineCount,
                 @Schema(type = "string", example = "99.00") String totalAmount,
                 @Schema(type = "string", example = "11.00") String discountAmount) implements SaleListItem {
    }

    @Schema(name = "SaleOwnerListItem")
    record Owner(long id, long number, Instant postedAt, LocalDate businessDate, SaleView.Cashier cashier,
                 String paymentMethod, int lineCount,
                 @Schema(type = "string", example = "99.00") String totalAmount,
                 @Schema(type = "string", example = "11.00") String discountAmount,
                 @Schema(type = "string", example = "22.00") String grossProfit) implements SaleListItem {
    }

    static SaleListItem of(Sale sale, boolean owner, String cashierName) {
        var cashier = new SaleView.Cashier(sale.getCashierId(), cashierName);
        String total = SaleView.text(sale.getTotalAmount());
        String discount = SaleView.text(sale.getDiscountAmount());
        if (owner) {
            return new Owner(sale.getId(), sale.getNumber(), sale.getPostedAt(), sale.getBusinessDate(), cashier,
                    sale.getPaymentMethod().name(), sale.getItems().size(), total, discount,
                    SaleView.text(sale.getTotalAmount().subtract(sale.getCostAmount())));
        }
        return new Staff(sale.getId(), sale.getNumber(), sale.getPostedAt(), sale.getBusinessDate(), cashier,
                sale.getPaymentMethod().name(), sale.getItems().size(), total, discount);
    }
}
