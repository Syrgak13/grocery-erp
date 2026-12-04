package kg.groceryerp.expenses.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.expenses.domain.CategoryTotal;
import kg.groceryerp.expenses.domain.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId}; удалённые расходы видны только в аудите. */
public interface ExpenseRepository extends Repository<Expense, Long> {

    Expense saveAndFlush(Expense expense);

    @Query("select e from Expense e where e.storeId = :storeId and e.id = :id and e.deletedAt is null")
    Optional<Expense> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    /** {@code categoryId = 0} — все категории (PostgreSQL не выводит тип для {@code :x is null}). */
    @Query("""
            select e from Expense e where e.storeId = :storeId and e.deletedAt is null
              and e.expenseDate between :from and :to and (:categoryId = 0 or e.categoryId = :categoryId)
            order by e.expenseDate desc, e.id desc""")
    Page<Expense> search(@Param("storeId") long storeId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                         @Param("categoryId") long categoryId, Pageable pageable);

    @Query("""
            select new kg.groceryerp.expenses.domain.CategoryTotal(e.categoryId, sum(e.amount)) from Expense e
            where e.storeId = :storeId and e.deletedAt is null and e.expenseDate between :from and :to
              and (:categoryId = 0 or e.categoryId = :categoryId)
            group by e.categoryId""")
    List<CategoryTotal> totals(@Param("storeId") long storeId, @Param("from") LocalDate from,
                               @Param("to") LocalDate to, @Param("categoryId") long categoryId);
}
