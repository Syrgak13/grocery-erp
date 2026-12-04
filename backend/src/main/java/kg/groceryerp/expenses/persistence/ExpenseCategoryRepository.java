package kg.groceryerp.expenses.persistence;

import java.util.List;
import java.util.Optional;
import kg.groceryerp.expenses.domain.ExpenseCategory;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface ExpenseCategoryRepository extends Repository<ExpenseCategory, Long> {

    ExpenseCategory saveAndFlush(ExpenseCategory category);

    @Query("select c from ExpenseCategory c where c.storeId = :storeId and c.id = :id")
    Optional<ExpenseCategory> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    /** Стандартные первыми, затем свои по алфавиту. */
    @Query("select c from ExpenseCategory c where c.storeId = :storeId order by c.system desc, lower(c.name), c.id")
    List<ExpenseCategory> list(@Param("storeId") long storeId);

    @Query("""
            select count(c) > 0 from ExpenseCategory c
            where c.storeId = :storeId and lower(c.name) = lower(:name) and c.id <> :exceptId""")
    boolean nameTaken(@Param("storeId") long storeId, @Param("name") String name, @Param("exceptId") long exceptId);
}
