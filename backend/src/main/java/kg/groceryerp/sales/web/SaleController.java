package kg.groceryerp.sales.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.sales.application.SaleService;
import kg.groceryerp.sales.domain.PaymentMethod;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Касса и продажи (API.md §5.7). Продавать может любой сотрудник магазина. */
@RestController
@RequestMapping("/api/v1/sales")
@Tag(name = "Касса")
class SaleController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private final SaleService sales;

    SaleController(SaleService sales) {
        this.sales = sales;
    }

    @PostMapping("/quote")
    @Authenticated
    @Operation(summary = "Расчёт чека без проведения: цены, партии по FEFO, скидки, предупреждения (FR-093, FR-145)")
    QuoteView quote(CurrentUser user, @RequestBody SaleRequest request) {
        return QuoteView.of(sales.quote(user, request == null ? null : request.input()));
    }

    @PostMapping
    @Authenticated
    @Operation(summary = "Провести продажу: FEFO, движения SALE, себестоимость по средней; заголовок Idempotency-Key (FR-095, FR-096)")
    ResponseEntity<SaleView> post(CurrentUser user, @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key,
                                  @RequestBody SaleRequest request) {
        var outcome = sales.post(user, IdempotencyService.parseKey(key), request == null ? null : request.input());
        var builder = ResponseEntity.status(HttpStatus.CREATED);
        if (outcome.replayed()) {
            builder.header(REPLAYED, "true");
        }
        return builder.body(view(user, outcome.sale()));
    }

    @GetMapping
    @Authenticated
    @Operation(summary = "История продаж: STAFF — свои за сегодня, OWNER — все с фильтрами (FR-099)")
    PageResponse<SaleListItem> list(CurrentUser user,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(required = false) Long cashierId,
                                    @RequestParam(required = false) PaymentMethod paymentMethod,
                                    @RequestParam(required = false) Long number,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var result = sales.list(user, new SaleService.Filters(from, to, cashierId, paymentMethod, number), page, size);
        var names = sales.cashierNames(user, result.getContent());
        return new PageResponse<>(result.getContent().stream()
                .map(s -> SaleListItem.of(s, user.isOwner(), names.get(s.getCashierId()))).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/my-summary")
    @Authenticated
    @Operation(summary = "Число и сумма своих чеков за сегодня (FR-158)")
    SummaryView mySummary(CurrentUser user) {
        var summary = sales.mySummary(user);
        return new SummaryView(summary.count(), SaleView.text(summary.total()));
    }

    @GetMapping("/{id}")
    @Authenticated
    @Operation(summary = "Продажа с распределением по партиям; STAFF — только свой чек за сегодня (AC-POS-08)")
    SaleView get(CurrentUser user, @PathVariable long id) {
        return view(user, sales.get(user, id));
    }

    private SaleView view(CurrentUser user, kg.groceryerp.sales.domain.Sale sale) {
        String name = sales.cashierNames(user, List.of(sale)).get(sale.getCashierId());
        return SaleView.of(sale, user.isOwner(), name, sales.batchNumbers(user, sale));
    }

    @Schema(name = "SaleSummaryView")
    record SummaryView(long count, @Schema(type = "string", example = "1250.00") String totalAmount) {
    }
}
