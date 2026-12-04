package kg.groceryerp.suppliers.web;

/** Ответ на сохранение: {@code duplicateName} — есть другой действующий поставщик с тем же названием (AC-SUP-01). */
public record SupplierSaveResponse(SupplierOwnerView supplier, boolean duplicateName) {
}
