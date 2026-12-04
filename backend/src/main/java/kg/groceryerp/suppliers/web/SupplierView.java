package kg.groceryerp.suppliers.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** Поставщик: STAFF получает только {@code id} и {@code name} (FR-047, AC-SUP-04). */
@Schema(oneOf = {SupplierOwnerView.class, SupplierStaffView.class})
public sealed interface SupplierView permits SupplierOwnerView, SupplierStaffView {
}
