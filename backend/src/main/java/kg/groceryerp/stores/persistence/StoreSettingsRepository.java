package kg.groceryerp.stores.persistence;

import java.util.Optional;
import kg.groceryerp.stores.domain.StoreSettings;
import org.springframework.data.repository.Repository;

public interface StoreSettingsRepository extends Repository<StoreSettings, Long> {

    StoreSettings save(StoreSettings settings);

    StoreSettings saveAndFlush(StoreSettings settings);

    Optional<StoreSettings> findByStoreId(long storeId);
}
