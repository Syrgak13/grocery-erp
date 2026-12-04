package kg.groceryerp.inventory.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.inventory.domain.Batch;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface BatchRepository extends Repository<Batch, Long> {

    Batch save(Batch batch);

    @Query("select b from Batch b where b.storeId = :storeId and b.id = :id")
    Optional<Batch> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select b from Batch b where b.storeId = :storeId and b.id in :ids")
    List<Batch> findAllInStore(@Param("storeId") long storeId, @Param("ids") Collection<Long> ids);

    /** Партии — после товаров, по возрастанию id (ALGORITHMS §7.1). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Batch b where b.storeId = :storeId and b.id in :ids order by b.id")
    List<Batch> lockAll(@Param("storeId") long storeId, @Param("ids") Collection<Long> ids);

    /** Все партии с остатком у товаров документа — после блокировки товаров, по возрастанию id. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Batch b where b.storeId = :storeId and b.productId in :productIds and b.qtyOnHand > 0
            order by b.id""")
    List<Batch> lockWithStockOf(@Param("storeId") long storeId, @Param("productIds") Collection<Long> productIds);

    /** То же без блокировки — для предварительного расчёта чека (POST /sales/quote). */
    @Query("""
            select b from Batch b where b.storeId = :storeId and b.productId in :productIds and b.qtyOnHand > 0
            order by b.id""")
    List<Batch> findWithStockOf(@Param("storeId") long storeId, @Param("productIds") Collection<Long> productIds);

    @Query("""
            select new kg.groceryerp.inventory.persistence.BatchRef(b.id, b.productId) from Batch b
            where b.storeId = :storeId and b.id in :ids""")
    List<BatchRef> refsInStore(@Param("storeId") long storeId, @Param("ids") Collection<Long> ids);

    @Query("""
            select new kg.groceryerp.inventory.persistence.BatchRef(b.id, b.productId) from Batch b
            where b.storeId = :storeId and b.qtyOnHand > 0 and b.expiryDate < :today order by b.id""")
    List<BatchRef> expiredRefs(@Param("storeId") long storeId, @Param("today") java.time.LocalDate today);

    /** Истёкшие партии с остатком (BR-106): срок раньше {@code today}. */
    @Query("""
            select b from Batch b where b.storeId = :storeId and b.qtyOnHand > 0 and b.expiryDate < :today
            order by b.expiryDate, b.id""")
    List<Batch> findExpiredWithStock(@Param("storeId") long storeId, @Param("today") java.time.LocalDate today);

    /** Партии товара по сроку: сначала ближайший, без срока — в конце (FR-062). */
    @Query("""
            select b from Batch b where b.storeId = :storeId and b.productId = :productId
              and (:all = true or b.qtyOnHand > 0)
            order by b.expiryDate asc nulls last, b.receivedAt, b.id""")
    List<Batch> listForProduct(@Param("storeId") long storeId, @Param("productId") long productId,
                               @Param("all") boolean all);
}
