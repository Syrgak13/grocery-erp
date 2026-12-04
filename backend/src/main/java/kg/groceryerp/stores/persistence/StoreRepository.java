package kg.groceryerp.stores.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import kg.groceryerp.stores.domain.Store;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Магазин сам является арендатором: его ключ и есть {@code storeId} из {@code CurrentUser}. */
public interface StoreRepository extends Repository<Store, Long> {

    Store save(Store store);

    @Query("select s from Store s where s.id = :storeId")
    Optional<Store> findByStoreId(@Param("storeId") long storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Store s where s.id = :storeId")
    Optional<Store> lockByStoreId(@Param("storeId") long storeId);
}
