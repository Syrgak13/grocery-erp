package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import kg.groceryerp.catalog.domain.ProductDetails;
import kg.groceryerp.catalog.domain.Unit;
import kg.groceryerp.shared.money.Money;

/** {@code PUT /products/{id}}: поля карточки и версия (API.md §1.4). Штрихкоды меняются отдельными маршрутами. */
public record UpdateProductRequest(
        String name,
        Long categoryId,
        @NotNull Unit unit,
        @NotNull @Schema(type = "string", example = "55.00") Money retailPrice,
        @NotNull Boolean trackExpiry,
        Integer shelfLifeDays,
        @NotNull @Min(0) Long version) {

    ProductDetails details() {
        return new ProductDetails(name, categoryId, unit, retailPrice, trackExpiry, shelfLifeDays);
    }
}
