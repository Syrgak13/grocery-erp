package kg.groceryerp.inventory.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import kg.groceryerp.inventory.domain.ProductStock;
import kg.groceryerp.inventory.domain.ProductStockId;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface ProductStockRepository extends Repository<ProductStock, ProductStockId> {

    ProductStock save(ProductStock stock);

    /** Блокировка строк товаров по возрастанию product_id (ALGORITHMS §7.1): одинаковый порядок исключает взаимную блокировку. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ProductStock s where s.storeId = :storeId and s.productId in :ids order by s.productId")
    List<ProductStock> lockAll(@Param("storeId") long storeId, @Param("ids") Collection<Long> productIds);

    @Query("select s from ProductStock s where s.storeId = :storeId and s.productId in :ids")
    List<ProductStock> findAll(@Param("storeId") long storeId, @Param("ids") Collection<Long> productIds);
}
