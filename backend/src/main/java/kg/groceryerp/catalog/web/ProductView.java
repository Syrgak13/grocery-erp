package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Товар: разные схемы для OWNER и STAFF (FR-025, AC-CAT-06). В схеме STAFF полей себестоимости
 * и наценки нет вовсе — их нельзя «забыть скрыть» (CLAUDE.md, правило 7).
 */
@Schema(oneOf = {ProductOwnerView.class, ProductStaffView.class})
public sealed interface ProductView permits ProductOwnerView, ProductStaffView {
}
