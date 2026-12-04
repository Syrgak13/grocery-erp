package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.application.ProductData;
import kg.groceryerp.catalog.application.ProductQuery;
import kg.groceryerp.catalog.application.ProductService;
import kg.groceryerp.catalog.domain.ProductSortField;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Товары и штрихкоды (API.md §5.3). OWNER и STAFF получают разные схемы ответа (FR-025). */
@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Каталог")
class ProductController {

    private static final Map<String, ProductSortField> SORT_FIELDS = Map.of(
            "name", ProductSortField.NAME, "code", ProductSortField.CODE, "retailPrice", ProductSortField.RETAIL_PRICE);

    private final ProductService products;

    ProductController(ProductService products) {
        this.products = products;
    }

    @GetMapping
    @Authenticated
    @Operation(summary = "Список и поиск: название, код или штрихкод; категория с подкатегориями (FR-024, FR-038)")
    PageResponse<ProductView> list(CurrentUser user,
                                   @RequestParam(required = false) String q,
                                   @RequestParam(required = false) Long categoryId,
                                   @RequestParam(required = false) Boolean active,
                                   @RequestParam(required = false) Boolean trackExpiry,
                                   @RequestParam(defaultValue = "false") boolean lowStock,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   @RequestParam(defaultValue = "name,asc") String sort) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        String[] parts = sort.split(",", 2);
        ProductSortField field = SORT_FIELDS.get(parts[0].strip());
        if (field == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_SORT_FIELD, "sort", Map.of("field", parts[0].strip()));
        }
        boolean ascending = parts.length < 2 || !parts[1].strip().equalsIgnoreCase("desc");
        var result = products.list(user, new ProductQuery(q, categoryId, active, trackExpiry, lowStock, field, ascending, page, size));
        return new PageResponse<>(result.items().stream().map(data -> view(user, data)).toList(),
                result.page(), result.size(), result.totalItems(), result.totalPages());
    }

    @GetMapping("/lookup")
    @Authenticated
    @Operation(summary = "Касса: активный товар по штрихкоду или внутреннему коду; 404, если не найден")
    ProductView lookup(CurrentUser user, @RequestParam String barcode) {
        return products.lookup(user, barcode).map(data -> view(user, data))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    @GetMapping("/favorites")
    @Authenticated
    @Operation(summary = "Касса: товары-кнопки избранного по порядку (FR-091, D-046)")
    List<ProductView> favorites(CurrentUser user) {
        return products.favorites(user).stream().map(data -> view(user, data)).toList();
    }

    @PutMapping("/{id}/favorite")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отметить товар кнопкой избранного на кассе (до 24, D-046)")
    ProductOwnerView setFavorite(CurrentUser user, @PathVariable long id, @RequestBody FavoriteRequest request) {
        boolean favorite = request != null && Boolean.TRUE.equals(request.favorite());
        return ProductOwnerView.of(products.setFavorite(user, id, favorite, request == null ? null : request.sortOrder()));
    }

    @GetMapping("/{id}")
    @Authenticated
    @Operation(summary = "Карточка товара")
    ProductView get(CurrentUser user, @PathVariable long id) {
        return view(user, products.get(user, id));
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Создать товар (FR-021)")
    ResponseEntity<ProductOwnerView> create(CurrentUser user, @Valid @RequestBody ProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ProductOwnerView.of(products.create(user, request.details(), request.barcodes())));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить товар; смена цены попадает в историю цен (FR-022, FR-029)")
    ProductOwnerView update(CurrentUser user, @PathVariable long id, @Valid @RequestBody UpdateProductRequest request) {
        return ProductOwnerView.of(products.update(user, id, request.details(), request.version()));
    }

    @PostMapping("/{id}/archive")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "В архив: товар пропадает из кассы, штрихкоды освобождаются (FR-023)")
    ProductOwnerView archive(CurrentUser user, @PathVariable long id) {
        return ProductOwnerView.of(products.archive(user, id));
    }

    @PostMapping("/{id}/restore")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Восстановить из архива")
    ProductOwnerView restore(CurrentUser user, @PathVariable long id) {
        return ProductOwnerView.of(products.restore(user, id));
    }

    @GetMapping("/{id}/price-history")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "История розничных цен (FR-029)")
    List<PriceChangeView> priceHistory(CurrentUser user, @PathVariable long id) {
        return products.priceHistory(user, id).stream().map(PriceChangeView::of).toList();
    }

    @PostMapping("/{id}/barcodes")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Добавить штрихкод (FR-033–FR-035)")
    ProductOwnerView addBarcode(CurrentUser user, @PathVariable long id, @Valid @RequestBody BarcodeRequest request) {
        return ProductOwnerView.of(products.addBarcode(user, id, request.barcode()));
    }

    @PostMapping("/{id}/barcodes/generate")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Сгенерировать внутренний EAN-13 (FR-036)")
    ProductOwnerView generateBarcode(CurrentUser user, @PathVariable long id) {
        return ProductOwnerView.of(products.generateBarcode(user, id));
    }

    @DeleteMapping("/{id}/barcodes/{barcodeId}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Удалить штрихкод")
    ProductOwnerView removeBarcode(CurrentUser user, @PathVariable long id, @PathVariable long barcodeId) {
        return ProductOwnerView.of(products.removeBarcode(user, id, barcodeId));
    }

    private static ProductView view(CurrentUser user, ProductData data) {
        return user.isOwner() ? ProductOwnerView.of(data) : ProductStaffView.of(data);
    }
}
