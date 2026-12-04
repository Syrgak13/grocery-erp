package kg.groceryerp.returns.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.returns.api.ReturnFigures;
import kg.groceryerp.returns.persistence.ReturnQueries;
import kg.groceryerp.sales.api.SalesFigures.Grouping;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link ReturnFigures} поверх {@link ReturnQueries}. */
@Service
public class ReturnFiguresService implements ReturnFigures {

    private final ReturnQueries queries;

    public ReturnFiguresService(ReturnQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public Row totals(long storeId, LocalDate from, LocalDate to) {
        return queries.totals(storeId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOf) {
        return queries.grouped(storeId, from, to, grouping, categoryOf);
    }
}
