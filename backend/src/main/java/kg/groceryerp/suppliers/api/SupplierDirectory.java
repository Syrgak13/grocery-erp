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

    /** Сроки поставщика для пополнения (BR-130, BR-133): {@code null} — берётся настройка магазина. */
    record SupplierTerms(long id, String name, boolean active, Integer leadTimeDays, Integer orderCycleDays) {
    }

    /** Все поставщики магазина, включая архивных. */
    java.util.List<SupplierTerms> terms(long storeId);
}
