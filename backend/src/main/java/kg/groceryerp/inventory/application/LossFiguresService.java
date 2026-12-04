package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.inventory.persistence.LossQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link LossFigures} для модуля finance и отчёта по списаниям. */
@Service
public class LossFiguresService implements LossFigures {

    private final LossQueries queries;

    public LossFiguresService(LossQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal writeOffTotal(long storeId, LocalDate from, LocalDate to) {
        return queries.writeOffTotal(storeId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal stockCountNet(long storeId, LocalDate from, LocalDate to) {
        return queries.stockCountNet(storeId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Row> writeOffs(long storeId, LocalDate from, LocalDate to, Grouping grouping,
                               Map<Long, Long> categoryOfProduct) {
        return queries.writeOffs(storeId, from, to, grouping, categoryOfProduct);
    }
}
