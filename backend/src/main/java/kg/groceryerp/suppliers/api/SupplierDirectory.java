package kg.groceryerp.suppliers.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Поставщики для других модулей: приёмка проверяет, что поставщик действует (FR-042). */
public interface SupplierDirectory {

    record SupplierRef(long id, String name, boolean active) {
    }

    Optional<SupplierRef> find(long storeId, long supplierId);

    Map<Long, SupplierRef> findAll(long storeId, Collection<Long> supplierIds);
}
