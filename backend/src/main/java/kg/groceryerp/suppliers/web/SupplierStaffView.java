package kg.groceryerp.suppliers.web;

import kg.groceryerp.suppliers.domain.Supplier;

/** Поставщик для STAFF: только идентификатор и название (FR-047). */
public record SupplierStaffView(long id, String name) implements SupplierView {

    static SupplierStaffView of(Supplier supplier) {
        return new SupplierStaffView(supplier.getId(), supplier.getName());
    }
}
