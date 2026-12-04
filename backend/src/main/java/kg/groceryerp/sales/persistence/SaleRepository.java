package kg.groceryerp.sales.persistence;

import java.time.LocalDate;
import java.util.Optional;
import kg.groceryerp.sales.domain.PaymentMethod;
import kg.groceryerp.sales.domain.Sale;
import kg.groceryerp.sales.domain.SaleSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). Удаления и изменения нет. */
public interface SaleRepository extends Repository<Sale, Long> {

    Sale saveAndFlush(Sale sale);

    @Query("select s from Sale s where s.storeId = :storeId and s.id = :id")
    Optional<Sale> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    /**
     * История (FR-099): фильтры кроме дат необязательны; {@code cashierId} у STAFF всегда свой. Даты обязательны:
     * PostgreSQL не выводит тип для {@code :date is null} (сервис подставляет границы).
     */
    @Query("""
            select s from Sale s where s.storeId = :storeId
              and s.businessDate between :from and :to
              and (:cashierId is null or s.cashierId = :cashierId)
              and (:paymentMethod is null or s.paymentMethod = :paymentMethod)
              and (:number is null or s.number = :number)
            order by s.postedAt desc, s.id desc""")
    Page<Sale> search(@Param("storeId") long storeId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                      @Param("cashierId") Long cashierId, @Param("paymentMethod") PaymentMethod paymentMethod,
                      @Param("number") Long number, Pageable pageable);

    /** Сводка кассира за день (FR-158): число чеков и сумма. */
    @Query("""
            select new kg.groceryerp.sales.domain.SaleSummary(count(s), coalesce(sum(s.totalAmount), 0)) from Sale s
            where s.storeId = :storeId and s.cashierId = :cashierId and s.businessDate = :day""")
    SaleSummary summary(@Param("storeId") long storeId, @Param("cashierId") long cashierId, @Param("day") LocalDate day);
}
