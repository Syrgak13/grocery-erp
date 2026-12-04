package kg.groceryerp.sales.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import kg.groceryerp.sales.application.SaleService;
import kg.groceryerp.sales.domain.DiscountType;
import kg.groceryerp.sales.domain.PaymentMethod;

/**
 * Чек для расчёта и проведения (API.md §5.7). Для {@code /sales/quote} оплата и итог клиента не нужны.
 * Числа — строками (CLAUDE.md, правило 1).
 */
@Schema(name = "SaleRequest")
public record SaleRequest(List<Line> lines,
                          @Schema(type = "string", example = "5", nullable = true) String receiptDiscountPct,
                          PaymentMethod paymentMethod,
                          @Schema(type = "string", example = "1000.00", nullable = true) String cashReceived,
                          @Schema(type = "string", example = "735.50", description = "Итог на экране кассира")
                          String clientTotal) {

    @Schema(name = "SaleRequestLine")
    public record Line(Long productId,
                       @Schema(type = "string", example = "2") String quantity,
                       @Schema(nullable = true, description = "Партия, выбранная кассиром (BR-033)") Long manualBatchId,
                       @Schema(nullable = true) Discount discount,
                       @Schema(type = "string", example = "55.00", description = "Цена, которую видел кассир")
                       String clientUnitPrice) {
    }

    @Schema(name = "SaleLineDiscount")
    public record Discount(DiscountType type, @Schema(type = "string", example = "10") String value) {
    }

    SaleService.SaleInput input() {
        List<SaleService.LineInput> converted = lines == null ? null : lines.stream()
                .map(l -> l == null ? null : new SaleService.LineInput(l.productId(), l.quantity(), l.manualBatchId(),
                        l.discount() == null ? null : l.discount().type(),
                        l.discount() == null ? null : l.discount().value(), l.clientUnitPrice()))
                .toList();
        return new SaleService.SaleInput(converted, receiptDiscountPct, paymentMethod, cashReceived, clientTotal);
    }
}
