package kg.groceryerp.suppliers.web;

import kg.groceryerp.suppliers.domain.Supplier;

/** Поставщик для OWNER: контакты, сроки и версия для изменения (FR-041, FR-043). */
public record SupplierOwnerView(long id, String name, String contactPerson, String phone, String note,
                                Integer leadTimeDays, Integer orderCycleDays, boolean active, long version)
        implements SupplierView {

    static SupplierOwnerView of(Supplier s) {
        return new SupplierOwnerView(s.getId(), s.getName(), s.getContactPerson(), s.getPhone(), s.getNote(),
                s.getLeadTimeDays(), s.getOrderCycleDays(), s.isActive(), s.getVersion());
    }
}
