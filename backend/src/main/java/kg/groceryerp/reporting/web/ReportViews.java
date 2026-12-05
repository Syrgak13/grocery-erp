package kg.groceryerp.reporting.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.api.FinanceReports.SalesRow;
import kg.groceryerp.reporting.application.DashboardService;
import kg.groceryerp.reporting.application.ReportService;

/** Ответы отчётов (API.md §5.12): деньги и проценты — строки с 2 знаками, количество — с 3. */
final class ReportViews {

    private ReportViews() {
    }

    static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String qty(BigDecimal value) {
        return value == null ? null : value.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * Строка отчёта о продажах, прибыли, маржинальности и скидках. {@code key}: дата, id товара, категории
     * ({@code "0"} — без категории), кассира или способ оплаты; {@code quantity} — только для товара.
     */
    @Schema(name = "SalesReportRow")
    record SalesRowView(String key, String label, String unit, long saleCount,
                        @Schema(type = "string") String quantity,
                        @Schema(type = "string") String grossSales,
                        @Schema(type = "string") String markdown,
                        @Schema(type = "string") String lineDiscounts,
                        @Schema(type = "string") String receiptDiscounts,
                        @Schema(type = "string") String discounts,
                        @Schema(type = "string") String salesRevenue,
                        @Schema(type = "string") String returns,
                        @Schema(type = "string") String netRevenue,
                        @Schema(type = "string", nullable = true) String averageCheck,
                        @Schema(type = "string") String costOfSales,
                        @Schema(type = "string") String grossProfit,
                        @Schema(type = "string", nullable = true) String grossMarginPct,
                        long returnCount,
                        @Schema(type = "string", description = "Скидки возвращённых позиций (AC-DISC-08)")
                        String returnedDiscounts,
                        @Schema(type = "string", description = "Скидки за вычетом скидок возвращённых позиций")
                        String netDiscounts) {

        static SalesRowView of(SalesRow r, boolean withQuantity) {
            return new SalesRowView(r.key(), r.label(), r.unit(), r.saleCount(), withQuantity ? qty(r.quantity()) : null,
                    money(r.grossSales()), money(r.markdown()), money(r.lineDiscounts()), money(r.receiptDiscounts()),
                    money(r.discounts()), money(r.salesRevenue()), money(r.returns()), money(r.netRevenue()),
                    money(r.averageCheck()), money(r.costOfSales()), money(r.grossProfit()), money(r.grossMarginPct()),
                    r.returnCount(), money(r.returnedDiscounts()), money(r.netDiscounts()));
        }

        static List<SalesRowView> of(List<SalesRow> rows, boolean withQuantity) {
            return rows.stream().map(r -> of(r, withQuantity)).toList();
        }
    }

    @Schema(name = "SalesReportResponse")
    record SalesReportView(LocalDate from, LocalDate to, String groupBy, List<SalesRowView> rows, SalesRowView totals,
                           String disclaimer) {

        static SalesReportView of(ReportService.SalesReport report) {
            boolean product = report.groupBy() == kg.groceryerp.sales.api.SalesFigures.Grouping.PRODUCT;
            return new SalesReportView(report.period().from(), report.period().to(), report.groupBy().name(),
                    SalesRowView.of(report.rows(), product), SalesRowView.of(report.totals(), false),
                    ReportService.DISCLAIMER);
        }
    }

    @Schema(name = "MarginReportResponse")
    record MarginView(LocalDate from, LocalDate to, List<SalesRowView> products, List<SalesRowView> categories,
                      List<SalesRowView> topByProfit, List<SalesRowView> topByRevenue, SalesRowView totals,
                      String disclaimer) {

        static MarginView of(ReportService.MarginReport report) {
            return new MarginView(report.period().from(), report.period().to(), SalesRowView.of(report.products(), true),
                    SalesRowView.of(report.categories(), false), SalesRowView.of(report.topByProfit(), true),
                    SalesRowView.of(report.topByRevenue(), true), SalesRowView.of(report.totals(), false),
                    ReportService.DISCLAIMER);
        }
    }

    @Schema(name = "PnlLosses")
    record LossesView(@Schema(type = "string") String writeOffs, @Schema(type = "string") String stockCountNet,
                      @Schema(type = "string") String total) {
    }

    @Schema(name = "PnlExpenseCategory")
    record ExpenseLineView(long categoryId, String name, @Schema(type = "string") String amount) {
    }

    @Schema(name = "PnlExpenses")
    record ExpensesView(@Schema(type = "string") String total, List<ExpenseLineView> byCategory) {
    }

    /** API.md §5.12 PnlResponse; {@code grossMarginPct} — {@code null} при чистой выручке 0. */
    @Schema(name = "PnlResponse")
    record PnlView(LocalDate from, LocalDate to, @Schema(type = "string") String grossSales,
                   @Schema(type = "string") String discounts, @Schema(type = "string") String salesRevenue,
                   @Schema(type = "string") String returns, @Schema(type = "string") String netRevenue,
                   @Schema(type = "string") String costOfSales, @Schema(type = "string") String grossProfit,
                   @Schema(type = "string", nullable = true) String grossMarginPct, LossesView losses,
                   ExpensesView expenses, @Schema(type = "string") String operatingProfit, String disclaimer) {

        static PnlView of(FinanceReports.Pnl p) {
            return new PnlView(p.from(), p.to(), money(p.grossSales()), money(p.discounts()), money(p.salesRevenue()),
                    money(p.returns()), money(p.netRevenue()), money(p.costOfSales()), money(p.grossProfit()),
                    money(p.grossMarginPct()),
                    new LossesView(money(p.losses().writeOffs()), money(p.losses().stockCountNet()),
                            money(p.losses().total())),
                    new ExpensesView(money(p.expensesTotal()), p.expensesByCategory().stream()
                            .map(e -> new ExpenseLineView(e.categoryId(), e.name(), money(e.amount()))).toList()),
                    money(p.operatingProfit()), ReportService.DISCLAIMER);
        }
    }

    /** Строка отчёта по списаниям: {@code key} — причина, id товара или категории ({@code "0"} — без категории). */
    @Schema(name = "WriteOffReportRow")
    record WriteOffRowView(String key, String label, String unit, long documents,
                           @Schema(type = "string", nullable = true) String quantity,
                           @Schema(type = "string") String cost) {
    }

    @Schema(name = "WriteOffReportResponse")
    record WriteOffReportView(LocalDate from, LocalDate to, String groupBy, List<WriteOffRowView> rows,
                              @Schema(type = "string") String totalCost, String disclaimer) {

        static WriteOffReportView of(ReportService.WriteOffReport report) {
            boolean product = report.groupBy() == kg.groceryerp.inventory.api.LossFigures.Grouping.PRODUCT;
            return new WriteOffReportView(report.period().from(), report.period().to(), report.groupBy().name(),
                    report.rows().stream().map(r -> new WriteOffRowView(r.key(), r.label(), r.unit(), r.documents(),
                            product ? qty(r.quantity()) : null, money(r.cost()))).toList(),
                    money(report.totalCost()), ReportService.DISCLAIMER);
        }
    }

    @Schema(name = "DashboardFigures")
    record FiguresView(LocalDate from, LocalDate to, long saleCount, @Schema(type = "string") String salesRevenue,
                       @Schema(type = "string", nullable = true) String averageCheck,
                       @Schema(type = "string") String grossProfit,
                       long returnCount, @Schema(type = "string") String returns,
                       @Schema(type = "string") String netRevenue) {

        static FiguresView of(DashboardService.Figures f) {
            return new FiguresView(f.from(), f.to(), f.totals().saleCount(), money(f.totals().salesRevenue()),
                    money(f.totals().averageCheck()), money(f.totals().grossProfit()), f.totals().returnCount(),
                    money(f.totals().returns()), money(f.totals().netRevenue()));
        }
    }

    @Schema(name = "DashboardDay")
    record DayView(LocalDate date, long saleCount, @Schema(type = "string") String salesRevenue,
                   @Schema(type = "string") String grossProfit, @Schema(type = "string") String returns,
                   @Schema(type = "string") String netRevenue) {
    }

    /** Панель OWNER (FR-171): виджеты продаж; виджеты риска и заказов — Sprint 8–9. */
    @Schema(name = "OwnerDashboardResponse")
    record OwnerDashboardView(LocalDate businessDate, FiguresView today, FiguresView sameDayLastWeek,
                              FiguresView monthToDate, List<DayView> monthDays, String disclaimer) {

        static OwnerDashboardView of(DashboardService.OwnerDashboard d) {
            return new OwnerDashboardView(d.today(), FiguresView.of(d.todayFigures()), FiguresView.of(d.sameDayLastWeek()),
                    FiguresView.of(d.monthToDate()),
                    d.monthDays().stream().map(r -> new DayView(LocalDate.parse(r.key()), r.saleCount(),
                            money(r.salesRevenue()), money(r.grossProfit()), money(r.returns()),
                            money(r.netRevenue()))).toList(),
                    ReportService.DISCLAIMER);
        }
    }

    /** Панель STAFF (FR-173, AC-DASH-03): единственное денежное поле — сумма своих чеков за сегодня. */
    @Schema(name = "StaffDashboardResponse")
    record StaffDashboardView(LocalDate businessDate, ExpiryCounts expiry, List<LowStockItem> lowStock,
                              int lowStockTotal, long ownSaleCount, String ownRevenue) {

        @Schema(name = "StaffDashboardExpiry")
        record ExpiryCounts(int expired, int today, int critical, int high, int medium) {
        }

        @Schema(name = "StaffDashboardLowStock")
        record LowStockItem(long productId, String name, String unit, String stock, boolean urgent) {
        }

        static StaffDashboardView of(DashboardService.StaffDashboard d) {
            var e = d.expiry();
            return new StaffDashboardView(d.today(),
                    new ExpiryCounts(e.expired(), e.today(), e.critical(), e.high(), e.medium()),
                    d.lowStock().stream().map(i -> new LowStockItem(i.productId(), i.name(), i.unit(), qty(i.stock()),
                            i.urgent())).toList(),
                    d.lowStockTotal(), d.ownSaleCount(), money(d.ownRevenue()));
        }
    }
}
