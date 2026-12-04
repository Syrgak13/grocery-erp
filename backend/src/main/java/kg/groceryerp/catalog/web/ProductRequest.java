package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import kg.groceryerp.catalog.domain.ProductDetails;
import kg.groceryerp.catalog.domain.Unit;
import kg.groceryerp.shared.money.Money;

/**
 * {@code POST /products} (API.md §5.3, FR-021). Название 1–200, цена больше 0 и до 1 000 000,00
 * с двумя знаками, до 10 штрихкодов; эти правила проверяет домен, чтобы ошибки были одни и те же для создания и изменения.
 */
public record ProductRequest(
        String name,
        Long categoryId,
        @NotNull Unit unit,
        @NotNull @Schema(type = "string", example = "55.00") Money retailPrice,
        Boolean trackExpiry,
        Integer shelfLifeDays,
        List<String> barcodes) {

    ProductDetails details() {
        return new ProductDetails(name, categoryId, unit, retailPrice, trackExpiry == null || trackExpiry, shelfLifeDays);
    }
}
