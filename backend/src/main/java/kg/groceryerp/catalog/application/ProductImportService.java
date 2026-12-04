package kg.groceryerp.catalog.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import kg.groceryerp.catalog.api.ProductImport;
import kg.groceryerp.catalog.domain.Barcodes;
import kg.groceryerp.catalog.domain.Category;
import kg.groceryerp.catalog.domain.ProductDetails;
import kg.groceryerp.catalog.domain.Unit;
import kg.groceryerp.catalog.persistence.CategoryRepository;
import kg.groceryerp.catalog.persistence.ProductBarcodeRepository;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.money.Money;
import kg.groceryerp.shared.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Импорт товаров (FR-027, AC-CAT-08). Категория задаётся путём «Родитель/Дочерняя» (не глубже двух уровней,
 * AC-CATBC-04); недостающие создаются. Штрихкод не должен повторяться ни в файле, ни в магазине.
 */
@Service
public class ProductImportService implements ProductImport {

    static final int MAX_CATEGORY_NAME = 80;

    private final ProductService products;
    private final CategoryService categories;
    private final CategoryRepository categoryRepository;
    private final ProductBarcodeRepository barcodes;

    public ProductImportService(ProductService products, CategoryService categories, CategoryRepository categoryRepository,
                                ProductBarcodeRepository barcodes) {
        this.products = products;
        this.categories = categories;
        this.categoryRepository = categoryRepository;
        this.barcodes = barcodes;
    }

    @Override
    @Transactional(readOnly = true)
    public Checked check(long storeId, List<Row> rows) {
        List<RowError> errors = new ArrayList<>();
        Map<Integer, String> units = new HashMap<>();
        Map<Integer, Boolean> tracking = new HashMap<>();
        Set<String> seenBarcodes = new HashSet<>();
        for (Row row : rows) {
            Unit unit = unit(row.unit());
            if (unit == null) {
                errors.add(error(row, "unit", row.unit() == null || row.unit().isBlank()
                        ? ErrorCode.VALIDATION_REQUIRED : ErrorCode.VALIDATION_FORMAT));
            } else {
                units.put(row.line(), unit.name());
            }
            Boolean track = yesNo(row.trackExpiry());
            if (track == null) {
                errors.add(error(row, "trackExpiry", ErrorCode.VALIDATION_FORMAT));
                track = false;
            }
            tracking.put(row.line(), track);
            Money price = null;
            try {
                price = Money.of(DecimalInput.parse(row.retailPrice(), 2, 2, ErrorCode.VALIDATION_PRICE, "retailPrice"));
            } catch (BusinessException e) {
                errors.add(error(row, "retailPrice", e.code()));
            }
            Integer shelfLife = null;
            if (row.shelfLifeDays() != null && !row.shelfLifeDays().isBlank()) {
                try {
                    shelfLife = Integer.valueOf(row.shelfLifeDays().strip());
                } catch (NumberFormatException e) {
                    errors.add(error(row, "shelfLifeDays", ErrorCode.VALIDATION_FORMAT));
                }
            }
            if (price != null) {
                try {
                    new ProductDetails(row.name(), null, unit, price, track, shelfLife).validate();
                } catch (BusinessException e) {
                    errors.add(new RowError(row.line(), e.field() == null ? "name" : e.field(), e.code().name()));
                }
            }
            String categoryError = categoryPathError(row.category());
            if (categoryError != null) {
                errors.add(new RowError(row.line(), "category", categoryError));
            }
            if (row.barcode() != null && !row.barcode().isBlank()) {
                try {
                    String code = Barcodes.validate(row.barcode().strip(), "barcode");
                    if (!seenBarcodes.add(code) || barcodes.activeOwner(storeId, code).isPresent()) {
                        errors.add(error(row, "barcode", ErrorCode.BARCODE_DUPLICATE));
                    }
                } catch (BusinessException e) {
                    errors.add(error(row, "barcode", e.code()));
                }
            }
        }
        return new Checked(errors, units, tracking);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Integer, Long> create(CurrentUser user, List<Row> rows) {
        Map<String, Long> categoryIds = existingCategories(user.storeId());
        Map<Integer, Long> result = new LinkedHashMap<>();
        for (Row row : rows) {
            Long categoryId = categoryId(user, categoryIds, row.category());
            Money price = Money.of(DecimalInput.parse(row.retailPrice(), 2, 2, ErrorCode.VALIDATION_PRICE, "retailPrice"));
            Integer shelfLife = row.shelfLifeDays() == null || row.shelfLifeDays().isBlank() ? null
                    : Integer.valueOf(row.shelfLifeDays().strip());
            ProductDetails details = new ProductDetails(row.name(), categoryId, unit(row.unit()), price,
                    Boolean.TRUE.equals(yesNo(row.trackExpiry())), shelfLife);
            List<String> codes = row.barcode() == null || row.barcode().isBlank() ? List.of() : List.of(row.barcode().strip());
            result.put(row.line(), products.createProduct(user, details, codes));
        }
        return result;
    }

    /** Активные категории по пути в нижнем регистре: «молочные» и «молочные/сыры». */
    private Map<String, Long> existingCategories(long storeId) {
        List<Category> active = categoryRepository.listActive(storeId);
        Map<Long, Category> byId = new HashMap<>();
        active.forEach(c -> byId.put(c.getId(), c));
        Map<String, Long> result = new HashMap<>();
        for (Category c : active) {
            String key = c.getName().toLowerCase(Locale.ROOT);
            if (c.getParentId() != null) {
                Category parent = byId.get(c.getParentId());
                if (parent == null) {
                    continue;
                }
                key = parent.getName().toLowerCase(Locale.ROOT) + "/" + key;
            }
            result.put(key, c.getId());
        }
        return result;
    }

    private Long categoryId(CurrentUser user, Map<String, Long> known, String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        Long parentId = null;
        String key = "";
        for (String part : path.split("/")) {
            String name = part.strip();
            key = key.isEmpty() ? name.toLowerCase(Locale.ROOT) : key + "/" + name.toLowerCase(Locale.ROOT);
            Long id = known.get(key);
            if (id == null) {
                id = categories.create(user, parentId, name).getId();
                known.put(key, id);
            }
            parentId = id;
        }
        return parentId;
    }

    static String categoryPathError(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String[] parts = path.split("/", -1);
        if (parts.length > 2) {
            return ErrorCode.CATEGORY_DEPTH.name();
        }
        for (String part : parts) {
            String name = part.strip();
            if (name.isEmpty() || name.length() > MAX_CATEGORY_NAME) {
                return ErrorCode.VALIDATION_RANGE.name();
            }
        }
        return null;
    }

    static Unit unit(String text) {
        if (text == null) {
            return null;
        }
        return switch (text.strip().toLowerCase(Locale.ROOT)) {
            case "pcs", "шт", "шт." -> Unit.PCS;
            case "kg", "кг" -> Unit.KG;
            case "l", "л" -> Unit.L;
            default -> null;
        };
    }

    /** «да/нет», «yes/no», «1/0», «true/false»; пусто — нет. Неизвестное значение — null. */
    public static Boolean yesNo(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return switch (text.strip().toLowerCase(Locale.ROOT)) {
            case "да", "yes", "1", "true", "+" -> true;
            case "нет", "no", "0", "false", "-" -> false;
            default -> null;
        };
    }

    private static RowError error(Row row, String field, ErrorCode code) {
        return new RowError(row.line(), field, code.name());
    }

}
