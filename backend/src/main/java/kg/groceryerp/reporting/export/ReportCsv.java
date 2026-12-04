package kg.groceryerp.reporting.export;

import static kg.groceryerp.reporting.export.CsvTable.money;
import static kg.groceryerp.reporting.export.CsvTable.qty;
import static kg.groceryerp.reporting.export.CsvTable.text;

import java.time.LocalDate;
import java.util.Map;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.api.FinanceReports.SalesRow;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.reporting.application.ReportService;
import kg.groceryerp.sales.api.SalesFigures;

/** Экспорт отчётов в CSV из тех же результатов, что и экран (AC-REP-07); заголовки по-русски. */
public final class ReportCsv {

    private static final Map<String, String> PAYMENT = Map.of("CASH", "Наличные", "CARD", "Карта",
            "TRANSFER", "Перевод / QR");
    private static final Map<String, String> REASON = Map.of("EXPIRED", "Истёк срок", "DAMAGED", "Повреждение",
            "SPOILED", "Порча", "SHORTAGE", "Недостача", "RETURN_TO_SUPPLIER", "Возврат поставщику",
            "RETURN_DAMAGED", "Брак из возврата", "OTHER", "Другое");
    private static final Map<String, String> UNIT = Map.of("PCS", "шт", "KG", "кг", "L", "л");
    private static final Map<SalesFigures.Grouping, String> SALES_GROUP = Map.of(
            SalesFigures.Grouping.DAY, "День", SalesFigures.Grouping.PRODUCT, "Товар",
            SalesFigures.Grouping.CATEGORY, "Категория", SalesFigures.Grouping.CASHIER, "Кассир",
            SalesFigures.Grouping.PAYMENT_METHOD, "Способ оплаты");
    private static final Map<LossFigures.Grouping, String> LOSS_GROUP = Map.of(
            LossFigures.Grouping.REASON, "Причина", LossFigures.Grouping.PRODUCT, "Товар",
            LossFigures.Grouping.CATEGORY, "Категория");
    private static final String NO_CATEGORY = "Без категории";
    private static final String TOTAL = "Итого";

    private ReportCsv() {
    }

    public static byte[] sales(ReportService.SalesReport report) {
        boolean product = report.groupBy() == SalesFigures.Grouping.PRODUCT;
        CsvTable csv = table("Отчёт о продажах", report.period().from(), report.period().to());
        csv.header(SALES_GROUP.get(report.groupBy()), "Ед.", "Кол-во", "Чеков", "Выручка до скидок", "Скидки",
                "Выручка", "Возвраты", "Чистая выручка", "Средний чек");
        for (SalesRow r : report.rows()) {
            csv.row(text(label(report.groupBy(), r)), text(product ? UNIT.get(r.unit()) : ""),
                    product ? qty(r.quantity()) : "", Long.toString(r.saleCount()), money(r.grossSales()),
                    money(r.discounts()), money(r.salesRevenue()), money(r.returns()), money(r.netRevenue()),
                    money(r.averageCheck()));
        }
        SalesRow t = report.totals();
        csv.row(text(TOTAL), "", "", Long.toString(t.saleCount()), money(t.grossSales()), money(t.discounts()),
                money(t.salesRevenue()), money(t.returns()), money(t.netRevenue()), money(t.averageCheck()));
        return csv.bytes();
    }

    public static byte[] grossProfit(ReportService.SalesReport report) {
        CsvTable csv = table("Валовая прибыль", report.period().from(), report.period().to());
        csv.header(SALES_GROUP.get(report.groupBy()), "Чистая выручка", "Себестоимость", "Валовая прибыль", "Маржа, %");
        for (SalesRow r : report.rows()) {
            profitRow(csv, label(report.groupBy(), r), r);
        }
        profitRow(csv, TOTAL, report.totals());
        return csv.bytes();
    }

    public static byte[] margin(ReportService.MarginReport report) {
        CsvTable csv = table("Маржинальность", report.period().from(), report.period().to());
        csv.header("Товар", "Ед.", "Кол-во", "Чистая выручка", "Себестоимость", "Валовая прибыль", "Маржа, %");
        for (SalesRow r : report.products()) {
            csv.row(text(r.label()), text(UNIT.get(r.unit())), qty(r.quantity()), money(r.netRevenue()),
                    money(r.costOfSales()), money(r.grossProfit()), money(r.grossMarginPct()));
        }
        SalesRow t = report.totals();
        csv.row(text(TOTAL), "", "", money(t.netRevenue()), money(t.costOfSales()), money(t.grossProfit()),
                money(t.grossMarginPct()));
        csv.blank().header("Категория", "Чистая выручка", "Себестоимость", "Валовая прибыль", "Маржа, %");
        for (SalesRow r : report.categories()) {
            profitRow(csv, label(SalesFigures.Grouping.CATEGORY, r), r);
        }
        return csv.bytes();
    }

    public static byte[] discounts(ReportService.SalesReport report) {
        CsvTable csv = table("Отчёт по скидкам", report.period().from(), report.period().to());
        csv.header(SALES_GROUP.get(report.groupBy()), "Чеков", "Скидки на строку", "Скидки на чек", "Итого скидок",
                "Скидки возвращённых позиций", "Скидки за вычетом возвратов", "Уценка партий");
        for (SalesRow r : report.rows()) {
            discountRow(csv, label(report.groupBy(), r), r);
        }
        discountRow(csv, TOTAL, report.totals());
        return csv.bytes();
    }

    public static byte[] pnl(ReportService.PnlReport report) {
        FinanceReports.Pnl p = report.pnl();
        CsvTable csv = table("Отчёт о прибылях и убытках", report.period().from(), report.period().to());
        csv.header("Показатель", "Сумма");
        line(csv, "Выручка до скидок", money(p.grossSales()));
        line(csv, "Скидки", money(p.discounts()));
        line(csv, "Выручка", money(p.salesRevenue()));
        line(csv, "Возвраты", money(p.returns()));
        line(csv, "Чистая выручка", money(p.netRevenue()));
        line(csv, "Себестоимость продаж", money(p.costOfSales()));
        line(csv, "Валовая прибыль", money(p.grossProfit()));
        line(csv, "Валовая маржа, %", money(p.grossMarginPct()));
        line(csv, "Списания", money(p.losses().writeOffs()));
        line(csv, "Недостачи минус излишки по инвентаризации", money(p.losses().stockCountNet()));
        line(csv, "Потери, всего", money(p.losses().total()));
        for (FinanceReports.ExpenseLine e : p.expensesByCategory()) {
            line(csv, "Расходы: " + e.name(), money(e.amount()));
        }
        line(csv, "Расходы, всего", money(p.expensesTotal()));
        line(csv, "Операционная прибыль", money(p.operatingProfit()));
        return csv.bytes();
    }

    public static byte[] writeOffs(ReportService.WriteOffReport report) {
        boolean product = report.groupBy() == LossFigures.Grouping.PRODUCT;
        CsvTable csv = table("Отчёт по списаниям", report.period().from(), report.period().to());
        csv.header(LOSS_GROUP.get(report.groupBy()), "Ед.", "Кол-во", "Документов", "Себестоимость");
        for (FinanceReports.WriteOffRow r : report.rows()) {
            String name = switch (report.groupBy()) {
                case REASON -> REASON.getOrDefault(r.key(), r.key());
                case PRODUCT -> r.label();
                case CATEGORY -> "0".equals(r.key()) ? NO_CATEGORY : r.label();
            };
            csv.row(text(name), text(product ? UNIT.get(r.unit()) : ""), product ? qty(r.quantity()) : "",
                    Long.toString(r.documents()), money(r.cost()));
        }
        csv.row(text(TOTAL), "", "", "", money(report.totalCost()));
        return csv.bytes();
    }

    private static CsvTable table(String title, LocalDate from, LocalDate to) {
        return new CsvTable(ReportService.DISCLAIMER, title, from, to);
    }

    private static void profitRow(CsvTable csv, String label, SalesRow r) {
        csv.row(text(label), money(r.netRevenue()), money(r.costOfSales()), money(r.grossProfit()),
                money(r.grossMarginPct()));
    }

    private static void discountRow(CsvTable csv, String label, SalesRow r) {
        csv.row(text(label), Long.toString(r.saleCount()), money(r.lineDiscounts()), money(r.receiptDiscounts()),
                money(r.discounts()), money(r.returnedDiscounts()), money(r.netDiscounts()), money(r.markdown()));
    }

    private static void line(CsvTable csv, String name, String amount) {
        csv.row(text(name), amount);
    }

    private static String label(SalesFigures.Grouping grouping, SalesRow r) {
        return switch (grouping) {
            case DAY -> CsvTable.date(LocalDate.parse(r.key()));
            case PAYMENT_METHOD -> PAYMENT.getOrDefault(r.key(), r.key());
            case CATEGORY -> "0".equals(r.key()) ? NO_CATEGORY : r.label();
            case PRODUCT, CASHIER -> r.label();
        };
    }
}
