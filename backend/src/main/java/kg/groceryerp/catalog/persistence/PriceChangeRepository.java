package kg.groceryerp.catalog.persistence;

import java.util.List;
import kg.groceryerp.catalog.domain.PriceChange;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PriceChangeRepository extends Repository<PriceChange, Long> {

    PriceChange save(PriceChange change);

    @Query("""
            select c from PriceChange c where c.storeId = :storeId and c.productId = :productId
            order by c.changedAt desc, c.id desc""")
    List<PriceChange> listForProduct(@Param("storeId") long storeId, @Param("productId") long productId);
}
