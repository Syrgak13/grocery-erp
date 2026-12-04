package kg.groceryerp.reporting.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Locale;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.reporting.application.ReportService;
import kg.groceryerp.reporting.export.ReportCsv;
import kg.groceryerp.reporting.web.ReportViews.MarginView;
import kg.groceryerp.reporting.web.ReportViews.PnlView;
import kg.groceryerp.reporting.web.ReportViews.SalesReportView;
import kg.groceryerp.reporting.web.ReportViews.WriteOffReportView;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Управленческие отчёты (API.md §5.12): только OWNER, проверка на сервере (FR-156, AC-REP-04). Период по
 * умолчанию — текущий месяц, не длиннее 366 дней; каждый ответ несёт пометку {@code disclaimer} (FR-157).
 */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Отчёты")
class ReportController {

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/sales")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отчёт о продажах (FR-151): выручка до и после скидок, чеки, средний чек")
    SalesReportView sales(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          @RequestParam(required = false) SalesFigures.Grouping groupBy) {
        return SalesReportView.of(reports.sales(user, from, to, groupBy));
    }

    @GetMapping("/gross-profit")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Валовая прибыль (FR-152): чистая выручка − себестоимость из строк продаж")
    SalesReportView grossProfit(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                @RequestParam(required = false) SalesFigures.Grouping groupBy) {
        return SalesReportView.of(reports.sales(user, from, to, groupBy));
    }

    @GetMapping("/pnl")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Управленческий P&L (FR-153): валовая прибыль − потери − расходы")
    PnlView pnl(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return PnlView.of(reports.pnl(user, from, to).pnl());
    }

    @GetMapping("/margin")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Маржинальность товаров и категорий, топ-20 по прибыли и по выручке (FR-154)")
    MarginView margin(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return MarginView.of(reports.margin(user, from, to));
    }

    @GetMapping("/discounts")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Скидки по дням или кассирам (FR-107): на строку, на чек, уценка партий")
    SalesReportView discounts(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                              @RequestParam(required = false) SalesFigures.Grouping groupBy) {
        return SalesReportView.of(reports.discounts(user, from, to, groupBy));
    }

    @GetMapping("/write-offs")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Списания по причинам, товарам или категориям (FR-126); отмены вычитаются")
    WriteOffReportView writeOffs(CurrentUser user, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                 @RequestParam(required = false) LossFigures.Grouping groupBy) {
        return WriteOffReportView.of(reports.writeOffs(user, from, to, groupBy));
    }

    @GetMapping("/{name}/export")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Экспорт отчёта в CSV (FR-155): UTF-8 с BOM, «;», первая строка — пометка FR-157")
    ResponseEntity<byte[]> export(CurrentUser user, @PathVariable String name,
                                  @RequestParam(defaultValue = "csv") String format,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(required = false) String groupBy) {
        if (!"csv".equals(format)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "format");
        }
        byte[] body = switch (name) {
            case "sales" -> ReportCsv.sales(reports.sales(user, from, to, salesGrouping(groupBy)));
            case "gross-profit" -> ReportCsv.grossProfit(reports.sales(user, from, to, salesGrouping(groupBy)));
            case "pnl" -> ReportCsv.pnl(reports.pnl(user, from, to));
            case "margin" -> ReportCsv.margin(reports.margin(user, from, to));
            case "discounts" -> ReportCsv.discounts(reports.discounts(user, from, to, salesGrouping(groupBy)));
            case "write-offs" -> ReportCsv.writeOffs(reports.writeOffs(user, from, to, lossGrouping(groupBy)));
            default -> throw new BusinessException(ErrorCode.NOT_FOUND);
        };
        var period = reports.period(from, to);
        String file = name + "_" + period.from() + "_" + period.to() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    private static SalesFigures.Grouping salesGrouping(String value) {
        return parse(SalesFigures.Grouping.class, value);
    }

    private static LossFigures.Grouping lossGrouping(String value) {
        return parse(LossFigures.Grouping.class, value);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "groupBy");
        }
    }
}
