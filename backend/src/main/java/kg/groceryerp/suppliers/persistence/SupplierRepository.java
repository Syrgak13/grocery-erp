package kg.groceryerp.suppliers.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.suppliers.domain.Supplier;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface SupplierRepository extends Repository<Supplier, Long> {

    Supplier saveAndFlush(Supplier supplier);

    @Query("select s from Supplier s where s.storeId = :storeId and s.id = :id")
    Optional<Supplier> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select s from Supplier s where s.storeId = :storeId and s.id in :ids")
    List<Supplier> findAllInStore(@Param("storeId") long storeId, @Param("ids") Collection<Long> ids);

    @Query("select s from Supplier s where s.storeId = :storeId and (:all = true or s.active) order by lower(s.name), s.id")
    List<Supplier> list(@Param("storeId") long storeId, @Param("all") boolean all);

    @Query("""
            select count(s) > 0 from Supplier s
            where s.storeId = :storeId and s.active and lower(s.name) = lower(:name) and s.id <> :exceptId""")
    boolean activeNameTaken(@Param("storeId") long storeId, @Param("name") String name, @Param("exceptId") long exceptId);
}
