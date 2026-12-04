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
        boolean active,
        long version) implements ProductView {

    static ProductStaffView of(ProductData data) {
        var p = data.product();
        return new ProductStaffView(p.getId(), p.getCode(), p.getName(), CategoryRef.of(data.category()), p.getUnit(),
                p.getRetailPrice().toString(), p.isTrackExpiry(), p.getShelfLifeDays(),
                data.barcodes().stream().map(BarcodeView::of).toList(), p.isActive(), p.getVersion());
    }
}
