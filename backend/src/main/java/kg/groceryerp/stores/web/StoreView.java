package kg.groceryerp.stores.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Ответ {@code GET /store}: разные схемы для OWNER и STAFF (ROLE_PERMISSIONS §4.3) — поле нельзя
 * «забыть скрыть», потому что в схеме STAFF его просто нет (CLAUDE.md, правило 7).
 */
@Schema(oneOf = {StoreOwnerView.class, StoreStaffView.class})
public sealed interface StoreView permits StoreOwnerView, StoreStaffView {
}
