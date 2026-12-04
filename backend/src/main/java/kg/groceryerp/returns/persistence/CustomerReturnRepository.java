package kg.groceryerp.returns.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.returns.domain.CustomerReturn;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). Удаления и изменения нет. */
public interface CustomerReturnRepository extends Repository<CustomerReturn, Long> {

    CustomerReturn saveAndFlush(CustomerReturn doc);

    @Query("select r from CustomerReturn r where r.storeId = :storeId and r.id = :id")
    Optional<CustomerReturn> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    /** История возвратов: даты обязательны (сервис подставляет границы), {@code postedBy} у STAFF всегда свой. */
    @Query("""
            select r from CustomerReturn r where r.storeId = :storeId
              and r.businessDate between :from and :to
              and (:postedBy is null or r.postedBy = :postedBy)
              and (:saleId is null or r.saleId = :saleId)
            order by r.postedAt desc, r.id desc""")
    Page<CustomerReturn> search(@Param("storeId") long storeId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                                @Param("postedBy") Long postedBy, @Param("saleId") Long saleId, Pageable pageable);

    @Query("select r from CustomerReturn r where r.storeId = :storeId and r.saleId = :saleId order by r.id")
    List<CustomerReturn> findBySale(@Param("storeId") long storeId, @Param("saleId") long saleId);
}
