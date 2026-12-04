package kg.groceryerp.returns.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.returns.application.ReturnService;
import kg.groceryerp.returns.domain.CustomerReturn;

/**
 * Что можно вернуть по чеку (API.md §5.8, P15). Себестоимости нет — схема одна для обеих ролей (правило 7).
 * {@code saleableLimit} — сколько из {@code returnable} примут годным; остальное в истёкших партиях станет браком
 * (FR-117).
 */
@Schema(name = "ReturnableSale")
record ReturnableView(long saleId, long saleNumber, LocalDate saleDate, Instant postedAt, String paymentMethod,
                      @Schema(type = "string", example = "450.00") String saleTotal,
                      int windowDays, LocalDate lastReturnDay,
                      @Schema(description = "Окно возврата истекло (BR-092): оформить нельзя") boolean windowExpired,
                      List<Line> lines, List<Previous> previousReturns) {

    @Schema(name = "ReturnableLine")
    record Line(long saleItemId, int lineNo, long productId, String productName, String unit,
                @Schema(type = "string", example = "3.000") String soldQty,
                @Schema(type = "string", example = "1.000") String returnedQty,
                @Schema(type = "string", example = "2.000") String returnableQty,
                @Schema(type = "string", example = "2.000") String saleableLimit,
                @Schema(type = "string", example = "100.00", description = "Итог строки после всех скидок")
                String lineTotal,
                @Schema(type = "string", example = "33.33") String returnedAmount) {
    }

    @Schema(name = "ReturnableSalePreviousReturn")
    record Previous(long id, long number, LocalDate businessDate,
                    @Schema(type = "string", example = "33.33") String refundAmount) {
    }

    static ReturnableView of(ReturnService.Returnable r) {
        var sale = r.sale();
        List<Line> lines = r.lines().stream().map(l -> new Line(l.line().id(), l.line().lineNo(), l.line().productId(),
                l.line().productName(), l.line().unit(), qty(l.line().quantity()), qty(l.line().returnedQty()),
                qty(l.returnable()), qty(l.saleableLimit()), money(l.line().totalAmount()),
                money(l.line().returnedAmount()))).toList();
        List<Previous> previous = r.previous().stream().map((CustomerReturn p) -> new Previous(p.getId(), p.getNumber(),
                p.getBusinessDate(), money(p.getRefundAmount()))).toList();
        return new ReturnableView(sale.id(), sale.number(), sale.businessDate(), sale.postedAt(), sale.paymentMethod(),
                money(sale.totalAmount()), r.windowDays(), r.lastReturnDay(), r.windowExpired(), lines, previous);
    }

    static String qty(BigDecimal value) {
        return value.setScale(3).toPlainString();
    }

    static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2).toPlainString();
    }
}
