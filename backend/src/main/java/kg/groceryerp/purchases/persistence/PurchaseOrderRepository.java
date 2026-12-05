package kg.groceryerp.purchases.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.purchases.domain.PurchaseOrder;
import kg.groceryerp.purchases.domain.PurchaseOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Заказы поставщику; каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface PurchaseOrderRepository extends Repository<PurchaseOrder, Long> {

    PurchaseOrder saveAndFlush(PurchaseOrder order);

    @Query("select o from PurchaseOrder o where o.storeId = :storeId and o.id = :id")
    Optional<PurchaseOrder> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select count(o) > 0 from PurchaseOrder o where o.storeId = :storeId and o.id = :id")
    boolean existsInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.storeId = :storeId and o.id = :id")
    Optional<PurchaseOrder> lockInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("""
            select o from PurchaseOrder o where o.storeId = :storeId
              and (:status is null or o.status = :status)
              and (:supplierId is null or o.supplierId = :supplierId)
            order by o.createdAt desc, o.id desc""")
    Page<PurchaseOrder> search(@Param("storeId") long storeId, @Param("status") PurchaseOrderStatus status,
                               @Param("supplierId") Long supplierId, Pageable pageable);

    /** Открытые заказы (BR-150) по ожидаемой дате. */
    @Query("""
            select o from PurchaseOrder o where o.storeId = :storeId
              and o.status in (kg.groceryerp.purchases.domain.PurchaseOrderStatus.ORDERED,
                               kg.groceryerp.purchases.domain.PurchaseOrderStatus.PARTIALLY_RECEIVED)
            order by o.expectedDate, o.number""")
    List<PurchaseOrder> open(@Param("storeId") long storeId);
}
