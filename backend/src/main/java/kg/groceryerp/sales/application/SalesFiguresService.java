package kg.groceryerp.sales.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.sales.persistence.SalesReportQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesFigures} для модуля finance и отчётов. */
@Service
public class SalesFiguresService implements SalesFigures {

    private final SalesReportQueries queries;

    public SalesFiguresService(SalesReportQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public Row totals(long storeId, LocalDate from, LocalDate to) {
        return queries.totals(storeId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping,
                             Map<Long, Long> categoryOfProduct) {
        return queries.grouped(storeId, from, to, grouping, categoryOfProduct);
    }
}
