package kg.groceryerp.inventory.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import kg.groceryerp.inventory.domain.StockCount;
import kg.groceryerp.inventory.domain.StockCountStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface StockCountRepository extends Repository<StockCount, Long> {

    StockCount saveAndFlush(StockCount count);

    void delete(StockCount count);

    @Query("select c from StockCount c where c.storeId = :storeId and c.id = :id")
    Optional<StockCount> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select count(c) > 0 from StockCount c where c.storeId = :storeId and c.id = :id")
    boolean existsInStore(@Param("storeId") long storeId, @Param("id") long id);

    /** Ввод и проведение идут под блокировкой документа: несколько сотрудников вводят факт одновременно. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from StockCount c where c.storeId = :storeId and c.id = :id")
    Optional<StockCount> lockInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("""
            select c from StockCount c where c.storeId = :storeId
              and (:status is null or c.status = :status)
              and (:includeQuick = true or c.scopeType <> kg.groceryerp.inventory.domain.StockCountScope.QUICK)
            order by c.createdAt desc, c.id desc""")
    Page<StockCount> search(@Param("storeId") long storeId, @Param("status") StockCountStatus status,
                            @Param("includeQuick") boolean includeQuick, Pageable pageable);
}
