package kg.groceryerp.sales.application;

import java.util.List;
import java.util.Optional;
import kg.groceryerp.sales.api.SaleReturns;
import kg.groceryerp.sales.persistence.SaleReturnQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link SaleReturns} поверх {@link SaleReturnQueries}. */
@Service
public class SaleReturnsService implements SaleReturns {

    private final SaleReturnQueries queries;

    public SaleReturnsService(SaleReturnQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SoldSale> find(long storeId, long saleId) {
        return queries.find(storeId, saleId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findIdByNumber(long storeId, long number) {
        return queries.findIdByNumber(storeId, number);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SoldSale> lockForReturn(long storeId, long saleId) {
        return queries.find(storeId, saleId, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordReturned(long storeId, List<Returned> lines) {
        for (Returned line : lines) {
            queries.addReturnedToLine(storeId, line.saleItemId(), line.quantity(), line.amount());
            for (ReturnedPart part : line.parts()) {
                queries.addReturnedToPart(storeId, part.allocationId(), part.quantity());
            }
        }
    }
}
