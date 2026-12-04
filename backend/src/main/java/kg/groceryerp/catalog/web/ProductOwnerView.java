package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import kg.groceryerp.catalog.application.ProductData;
import kg.groceryerp.catalog.domain.Unit;
import kg.groceryerp.catalog.web.ProductParts.BarcodeView;
import kg.groceryerp.catalog.web.ProductParts.CategoryRef;

/**
 * Товар для OWNER: плюс себестоимость, последняя закупочная цена и наценка (FR-025).
 * До первой приёмки (Sprint 3) эти поля пустые — данных о закупках ещё нет.
 */
public record ProductOwnerView(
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
        long version,
        @Schema(description = "Единицу нельзя изменить: по товару уже есть движения (FR-030)") boolean unitLocked,
        @Schema(type = "string", nullable = true, example = "41.2500") String avgCost,
        @Schema(type = "string", nullable = true, example = "42.00") String lastPurchasePrice,
        @Schema(type = "string", nullable = true, example = "33.33") String markupPct) implements ProductView {

    static ProductOwnerView of(ProductData data) {
        var p = data.product();
        return new ProductOwnerView(p.getId(), p.getCode(), p.getName(), CategoryRef.of(data.category()), p.getUnit(),
                p.getRetailPrice().toString(), p.isTrackExpiry(), p.getShelfLifeDays(),
                data.barcodes().stream().map(BarcodeView::of).toList(), p.isActive(), p.getVersion(),
                p.isHasMovements(), null, null, null);
    }
}
