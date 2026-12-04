package kg.groceryerp.sales.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.sales.application.SaleService;

/**
 * Предварительный расчёт чека (POST /sales/quote): цены сервера, распределение по партиям, скидки и
 * предупреждения. Себестоимости нет; BELOW_COST получает только OWNER (BR-085).
 */
@Schema(name = "SaleQuoteView")
public record QuoteView(List<Line> lines,
                        @Schema(type = "string", example = "110.00") String grossAmount,
                        @Schema(type = "string", example = "11.00") String discountAmount,
                        @Schema(type = "string", example = "99.00") String totalAmount,
                        List<Warning> warnings) {

    @Schema(name = "SaleQuoteLine")
    public record Line(int line, long productId, String productName, String unit,
                       @Schema(type = "string", example = "2.000") String quantity,
                       @Schema(type = "string", example = "55.00") String basePrice,
                       @Schema(type = "string", example = "110.00") String grossAmount,
                       @Schema(type = "string", example = "0.00") String markdownAmount,
                       @Schema(type = "string", example = "11.00") String lineDiscountAmount,
                       @Schema(type = "string", example = "0.00") String receiptDiscountAmount,
                       @Schema(type = "string", example = "99.00") String totalAmount,
                       List<Part> parts) {
    }

    @Schema(name = "SaleQuotePart")
    public record Part(long batchId, long batchNumber, LocalDate expiryDate,
                       @Schema(type = "string", example = "2.000") String quantity,
                       @Schema(type = "string", example = "55.00") String unitPrice,
                       boolean manual) {
    }

    /** {@code code}: EXPIRES_SOON (партия истекает сегодня или завтра, FR-145) или BELOW_COST (только OWNER). */
    @Schema(name = "SaleQuoteWarning")
    public record Warning(int line, String code) {
    }

    static QuoteView of(SaleService.Quote quote) {
        List<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < quote.lines().size(); i++) {
            var l = quote.lines().get(i);
            var p = l.product();
            List<Part> parts = l.plan().parts().stream().map(part -> new Part(part.batchId(), part.batchNumber(),
                    part.expiryDate(), part.quantity().setScale(3).toPlainString(),
                    SaleView.text(part.markdownPrice() == null ? p.retailPrice() : part.markdownPrice().min(p.retailPrice())),
                    part.manual())).toList();
            lines.add(new Line(i, p.id(), p.name(), p.unit(), l.quantity().setScale(3).toPlainString(),
                    SaleView.text(p.retailPrice()), SaleView.text(l.money().gross()), SaleView.text(l.money().markdown()),
                    SaleView.text(l.money().lineDiscount()), SaleView.text(l.money().receiptDiscount()),
                    SaleView.text(l.money().total()), parts));
        }
        return new QuoteView(lines, SaleView.text(quote.money().gross()), SaleView.text(quote.money().discount()),
                SaleView.text(quote.money().total()),
                quote.warnings().stream().map(w -> new Warning(w.line(), w.code())).toList());
    }
}
