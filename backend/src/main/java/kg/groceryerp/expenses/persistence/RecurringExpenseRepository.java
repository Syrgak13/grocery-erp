package kg.groceryerp.expenses.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.expenses.domain.RecurringExpense;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Шаблоны повторяющихся расходов (FR-166); каждый метод принимает {@code storeId}. */
public interface RecurringExpenseRepository extends Repository<RecurringExpense, Long> {

    RecurringExpense saveAndFlush(RecurringExpense template);

    @Query("select r from RecurringExpense r where r.storeId = :storeId order by r.active desc, r.dayOfMonth, r.id")
    List<RecurringExpense> list(@Param("storeId") long storeId);

    @Query("select r from RecurringExpense r where r.storeId = :storeId and r.id = :id")
    Optional<RecurringExpense> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    /** Ночная задача блокирует действующие шаблоны магазина: повторный или параллельный запуск не создаст дубль. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecurringExpense r where r.storeId = :storeId and r.active = true order by r.id")
    List<RecurringExpense> lockActive(@Param("storeId") long storeId);
}
