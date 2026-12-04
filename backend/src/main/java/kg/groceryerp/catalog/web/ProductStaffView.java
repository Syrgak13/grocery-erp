package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import kg.groceryerp.catalog.application.ProductData;
import kg.groceryerp.catalog.domain.Unit;
import kg.groceryerp.catalog.web.ProductParts.BarcodeView;
import kg.groceryerp.catalog.web.ProductParts.CategoryRef;

/** Товар для STAFF (API.md §5.3). Остатки появятся вместе со складом (Sprint 3). */
public record ProductStaffView(
        long id,
        int code,
        String name,
        CategoryRef category,
        Unit unit,
        @Schema(type = "string", example = "55.00") String retailPrice,
        boolean trackExpiry,
        Integer shelfLifeDays,
        List<BarcodeView> barcodes,
        @Schema(type = "string", example = "12.000", description = "Остаток по всем партиям (FR-072)") String qtyOnHand,
        @Schema(type = "string", example = "10.000", description = "Доступно к продаже: без истёкших партий (FR-072)")
        String available,
        boolean active,
        @Schema(description = "Кнопка избранного на кассе (D-046)") boolean posFavorite,
        @Schema(nullable = true, description = "Место кнопки 1–24") Integer posSortOrder,
        long version) implements ProductView {

    static ProductStaffView of(ProductData data) {
        var p = data.product();
        return new ProductStaffView(p.getId(), p.getCode(), p.getName(), CategoryRef.of(data.category()), p.getUnit(),
                p.getRetailPrice().toString(), p.isTrackExpiry(), p.getShelfLifeDays(),
                data.barcodes().stream().map(BarcodeView::of).toList(),
                data.stock().qtyOnHand().toPlainString(), data.stock().available().toPlainString(), p.isActive(), p.isPosFavorite(), p.getPosSortOrder(), p.getVersion());
    }
}
