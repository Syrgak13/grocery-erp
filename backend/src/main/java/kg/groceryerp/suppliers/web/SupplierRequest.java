package kg.groceryerp.suppliers.web;

import jakarta.validation.constraints.Min;
import kg.groceryerp.suppliers.domain.SupplierDetails;

/**
 * {@code POST /suppliers} и {@code PUT /suppliers/{id}} (API.md §5.4). Для изменения обязательна
 * {@code version} (API.md §1.4); при создании её нет.
 */
public record SupplierRequest(String name, String contactPerson, String phone, String note, Integer leadTimeDays,
                              Integer orderCycleDays, @Min(0) Long version) {

    SupplierDetails details() {
        return new SupplierDetails(name, contactPerson, phone, note, leadTimeDays, orderCycleDays);
    }
}
