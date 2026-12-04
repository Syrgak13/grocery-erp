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
        @Schema(type = "string", example = "12.000", description = "Остаток по всем партиям (FR-072)") String qtyOnHand,
        @Schema(type = "string", example = "10.000", description = "Доступно к продаже: без истёкших партий (FR-072)")
        String available,
        boolean active,
        @Schema(description = "Кнопка избранного на кассе (D-046)") boolean posFavorite,
        @Schema(nullable = true, description = "Место кнопки 1–24") Integer posSortOrder,
        long version,
        @Schema(description = "Единицу нельзя изменить: по товару уже есть движения (FR-030)") boolean unitLocked,
        @Schema(type = "string", nullable = true, example = "41.2500") String avgCost,
        @Schema(type = "string", nullable = true, example = "42.00") String lastPurchasePrice,
        @Schema(type = "string", nullable = true, example = "33.33") String markupPct) implements ProductView {

    static ProductOwnerView of(ProductData data) {
        var p = data.product();
        return new ProductOwnerView(p.getId(), p.getCode(), p.getName(), CategoryRef.of(data.category()), p.getUnit(),
                p.getRetailPrice().toString(), p.isTrackExpiry(), p.getShelfLifeDays(),
                data.barcodes().stream().map(BarcodeView::of).toList(),
                data.stock().qtyOnHand().toPlainString(), data.stock().available().toPlainString(), p.isActive(), p.isPosFavorite(), p.getPosSortOrder(), p.getVersion(),
                p.isHasMovements(), money4(data.stock().avgCost()), money4(data.stock().lastPurchasePrice()),
                markup(p.getRetailPrice().amount(), data.stock().avgCost()));
    }

    private static String money4(java.math.BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    /** Наценка к средней себестоимости, %: (цена − себестоимость) / себестоимость × 100, 2 знака HALF_UP. */
    static String markup(java.math.BigDecimal price, java.math.BigDecimal avgCost) {
        if (avgCost == null || avgCost.signum() == 0) {
            return null;
        }
        return price.subtract(avgCost).multiply(java.math.BigDecimal.valueOf(100))
                .divide(avgCost, 2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
