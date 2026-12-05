package kg.groceryerp.purchases.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.purchases.domain.Purchase;
import kg.groceryerp.purchases.domain.PurchaseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId}; {@code authorId} ограничивает STAFF своими документами. */
public interface PurchaseRepository extends Repository<Purchase, Long> {

    Purchase saveAndFlush(Purchase purchase);

    void delete(Purchase purchase);

    @Query("""
            select p from Purchase p where p.storeId = :storeId and p.id = :id
              and (:authorId is null or p.createdBy = :authorId)""")
    Optional<Purchase> findInStore(@Param("storeId") long storeId, @Param("id") long id, @Param("authorId") Long authorId);

    /** Проверка без загрузки сущности: иначе блокирующий запрос вернул бы уже загруженное, возможно устаревшее состояние. */
    @Query("""
            select count(p) > 0 from Purchase p where p.storeId = :storeId and p.id = :id
              and (:authorId is null or p.createdBy = :authorId)""")
    boolean existsInStore(@Param("storeId") long storeId, @Param("id") long id, @Param("authorId") Long authorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from Purchase p where p.storeId = :storeId and p.id = :id
              and (:authorId is null or p.createdBy = :authorId)""")
    Optional<Purchase> lockInStore(@Param("storeId") long storeId, @Param("id") long id, @Param("authorId") Long authorId);

    @Query("""
            select p from Purchase p where p.storeId = :storeId
              and (:authorId is null or p.createdBy = :authorId)
              and (:status is null or p.status = :status)
            order by p.createdAt desc, p.id desc""")
    Page<Purchase> search(@Param("storeId") long storeId, @Param("authorId") Long authorId,
                          @Param("status") PurchaseStatus status, Pageable pageable);

    /** FR-045: проведённые приёмки поставщика по дню проведения, новые сверху. */
    @Query("""
            select p from Purchase p where p.storeId = :storeId and p.supplierId = :supplierId
              and p.status = kg.groceryerp.purchases.domain.PurchaseStatus.POSTED
              and p.businessDate between :from and :to
            order by p.businessDate desc, p.id desc""")
    List<Purchase> postedBySupplier(@Param("storeId") long storeId, @Param("supplierId") long supplierId,
                                    @Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);

    /** FR-046: неоплаченные проведённые приёмки поставщика за всё время. */
    @Query("""
            select p from Purchase p where p.storeId = :storeId and p.supplierId = :supplierId
              and p.status = kg.groceryerp.purchases.domain.PurchaseStatus.POSTED
              and p.paymentStatus = kg.groceryerp.purchases.domain.PaymentStatus.UNPAID""")
    List<Purchase> unpaidBySupplier(@Param("storeId") long storeId, @Param("supplierId") long supplierId);
}
