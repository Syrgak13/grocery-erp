package kg.groceryerp.inventory.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import kg.groceryerp.inventory.domain.WriteOff;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). Удаления нет: документы неизменяемы. */
public interface WriteOffRepository extends Repository<WriteOff, Long> {

    WriteOff saveAndFlush(WriteOff writeOff);

    @Query("select w from WriteOff w where w.storeId = :storeId and w.id = :id")
    Optional<WriteOff> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select w from WriteOff w where w.storeId = :storeId and w.customerReturnId = :returnId")
    Optional<WriteOff> findByCustomerReturn(@Param("storeId") long storeId, @Param("returnId") long returnId);

    @Query("select count(w) > 0 from WriteOff w where w.storeId = :storeId and w.id = :id")
    boolean existsInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WriteOff w where w.storeId = :storeId and w.id = :id")
    Optional<WriteOff> lockInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("""
            select w from WriteOff w where w.storeId = :storeId
            order by w.postedAt desc, w.id desc""")
    Page<WriteOff> search(@Param("storeId") long storeId, Pageable pageable);
}
