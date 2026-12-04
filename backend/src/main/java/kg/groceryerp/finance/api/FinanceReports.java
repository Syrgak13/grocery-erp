package kg.groceryerp.finance.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.sales.api.SalesFigures;

/**
 * Финансовые показатели за период (FR-151–FR-154, FR-107, FR-126; ALGORITHMS §9). Модуль finance только читает
 * через {@code api} модулей sales, inventory и expenses и своих таблиц не имеет (ARCHITECTURE §4).
 * Возвраты читаются через {@code returns.api} по дню возврата (BR-096): уменьшают выручку и себестоимость периода
 * возврата, а исходная продажа не меняется.
 */
public interface FinanceReports {

    /**
     * Строка отчёта о продажах и прибыли. {@code label} — название товара, категории или ФИО кассира;
     * {@code null} для дня, способа оплаты и «без категории» ({@code key = "0"}).
     * {@code averageCheck} и {@code grossMarginPct} — {@code null}, когда делить не на что.
     * {@code quantity} — продано минус возвращено; {@code costOfSales} — за вычетом себестоимости возвратов.
     * {@code returnedDiscounts} — скидки возвращённых позиций, {@code netDiscounts} — скидки за их вычетом (AC-DISC-08).
     */
    record SalesRow(String key, String label, String unit, long saleCount, BigDecimal quantity, BigDecimal grossSales,
                    BigDecimal markdown, BigDecimal lineDiscounts, BigDecimal receiptDiscounts, BigDecimal discounts,
                    BigDecimal salesRevenue, BigDecimal returns, BigDecimal netRevenue, BigDecimal averageCheck,
                    BigDecimal costOfSales, BigDecimal grossProfit, BigDecimal grossMarginPct,
                    long returnCount, BigDecimal returnedDiscounts, BigDecimal netDiscounts) {
    }

    SalesRow salesTotals(long storeId, LocalDate from, LocalDate to);

    List<SalesRow> sales(long storeId, LocalDate from, LocalDate to, SalesFigures.Grouping grouping);

    /** Потери: списания за вычетом отмен и чистые недостачи инвентаризаций (D-037, D-060). */
    record Losses(BigDecimal writeOffs, BigDecimal stockCountNet, BigDecimal total) {
    }

    record ExpenseLine(long categoryId, String name, BigDecimal amount) {
    }

    /** Управленческий P&L (FR-153, API.md §5.12 PnlResponse). */
    record Pnl(LocalDate from, LocalDate to, BigDecimal grossSales, BigDecimal discounts, BigDecimal salesRevenue,
               BigDecimal returns, BigDecimal netRevenue, BigDecimal costOfSales, BigDecimal grossProfit,
               BigDecimal grossMarginPct, Losses losses, BigDecimal expensesTotal, List<ExpenseLine> expensesByCategory,
               BigDecimal operatingProfit) {
    }

    Pnl pnl(long storeId, LocalDate from, LocalDate to);

    /** Строка отчёта по списаниям: {@code label} — товар или категория, {@code null} для причины и «без категории». */
    record WriteOffRow(String key, String label, String unit, long documents, BigDecimal quantity, BigDecimal cost) {
    }

    List<WriteOffRow> writeOffs(long storeId, LocalDate from, LocalDate to, LossFigures.Grouping grouping);

    BigDecimal writeOffTotal(long storeId, LocalDate from, LocalDate to);
}
