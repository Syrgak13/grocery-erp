package kg.groceryerp.catalog.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.catalog.api.ProductStockView;
import kg.groceryerp.catalog.api.ProductStockView.StockSummary;
import kg.groceryerp.catalog.domain.Barcodes;
import kg.groceryerp.catalog.domain.Category;
import kg.groceryerp.catalog.domain.PriceChange;
import kg.groceryerp.catalog.domain.Product;
import kg.groceryerp.catalog.domain.ProductBarcode;
import kg.groceryerp.catalog.domain.ProductDetails;
import kg.groceryerp.catalog.persistence.CategoryRepository;
import kg.groceryerp.catalog.persistence.PriceChangeRepository;
import kg.groceryerp.catalog.persistence.ProductBarcodeRepository;
import kg.groceryerp.catalog.persistence.ProductRepository;
import kg.groceryerp.catalog.persistence.ProductSearch;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.web.PageResponse;
import kg.groceryerp.stores.api.StoreDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Товары и штрихкоды (FR-021–FR-030, FR-033–FR-038). */
@Service
public class ProductService implements ProductCatalog {

    static final int MAX_FAVORITES = 24;

    private static final int GENERATE_ATTEMPTS = 20;

    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final PriceChangeRepository prices;
    private final CategoryRepository categoryRepository;
    private final CategoryService categories;
    private final ProductSearch search;
    private final StoreDirectory stores;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final ProductStockView stock;
    private final kg.groceryerp.catalog.persistence.ReplenishmentProductQueries replenishment;

    public ProductService(ProductRepository products, ProductBarcodeRepository barcodes, PriceChangeRepository prices,
                          CategoryRepository categoryRepository, CategoryService categories, ProductSearch search,
                          StoreDirectory stores, AuditLog audit, BusinessClock clock, ProductStockView stock, kg.groceryerp.catalog.persistence.ReplenishmentProductQueries replenishment) {
        this.products = products;
        this.barcodes = barcodes;
        this.prices = prices;
        this.categoryRepository = categoryRepository;
        this.categories = categories;
        this.search = search;
        this.stores = stores;
        this.audit = audit;
        this.clock = clock;
        this.stock = stock;
        this.replenishment = replenishment;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductData> list(CurrentUser user, ProductQuery query) {
        String raw = query.q() == null || query.q().isBlank() ? null : query.q().strip();
        List<Long> categoryIds = query.categoryId() == null ? null : categories.withChildren(user.storeId(), query.categoryId());
        var result = search.search(new ProductSearch.Criteria(user.storeId(), raw == null ? null : normalize(raw), raw,
                raw == null ? null : parseCode(raw), categoryIds,
                query.lowStock() ? stock.productsWithAvailableStock(user.storeId()) : null, query.active(), query.trackExpiry(), query.sort(),
                query.ascending(), query.page(), query.size()));
        return PageResponse.of(assemble(user.storeId(), result.items()), query.page(), query.size(), result.total());
    }

    @Transactional(readOnly = true)
    public ProductData get(CurrentUser user, long id) {
        return assemble(user.storeId(), List.of(load(user.storeId(), id))).getFirst();
    }

    /**
     * Касса (NFR-001, AC-CATBC-09): точный поиск активного товара по штрихкоду или внутреннему коду.
     * Архивный товар не находится (AC-CAT-05).
     */
    @Transactional(readOnly = true)
    public Optional<ProductData> lookup(CurrentUser user, String code) {
        String value = code == null ? "" : code.strip();
        Optional<Product> found = barcodes.activeOwner(user.storeId(), value)
                .flatMap(id -> products.findInStore(user.storeId(), id));
        if (found.isEmpty()) {
            Integer internal = parseCode(value);
            found = internal == null ? Optional.empty() : products.findByCode(user.storeId(), internal);
        }
        return found.filter(Product::isActive).map(p -> assemble(user.storeId(), List.of(p)).getFirst());
    }

    @Transactional
    public ProductData create(CurrentUser user, ProductDetails details, List<String> rawBarcodes) {
        return get(user, createProduct(user, details, rawBarcodes));
    }

    /** Создание без сборки ответа — для импорта (FR-027), где важна скорость на 1 000 строк. */
    @Transactional
    public long createProduct(CurrentUser user, ProductDetails details, List<String> rawBarcodes) {
        details.validate();
        categories.requireActive(user.storeId(), details.categoryId(), "categoryId");
        List<String> codes = validateBarcodes(rawBarcodes);
        // FR-026, AC-CAT-09: следующий код под блокировкой строки магазина — два создания не получат один код
        stores.lockStore(user.storeId());
        int code = products.maxCode(user.storeId()) + 1;
        Product product = products.saveAndFlush(Product.create(user.storeId(), code, details, clock.now(), user.userId()));
        for (int i = 0; i < codes.size(); i++) {
            addBarcode(user, product, codes.get(i), "barcodes[" + i + "]");
        }
        prices.save(PriceChange.of(user.storeId(), product.getId(), null, product.getRetailPrice().amount(),
                user.userId(), clock.now()));
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PRODUCT_CREATED)
                .entity("product", product.getId())
                .change(null, Map.of("code", code, "name", product.getName(),
                        "retailPrice", product.getRetailPrice().toString())));
        return product.getId();
    }

    /** Изменение карточки с оптимистической блокировкой; смена цены — история и аудит (FR-022, FR-029). */
    @Transactional
    public ProductData update(CurrentUser user, long id, ProductDetails details, long version) {
        Product product = load(user.storeId(), id);
        if (product.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        details.validate();
        if (details.categoryId() != null && !details.categoryId().equals(product.getCategoryId())) {
            categories.requireActive(user.storeId(), details.categoryId(), "categoryId");
        }
        BigDecimal oldPrice = product.getRetailPrice().amount();
        Map<String, Object> before = snapshot(product);
        boolean priceChanged = product.update(details, clock.now(), user.userId());
        products.saveAndFlush(product);
        if (priceChanged) {
            prices.save(PriceChange.of(user.storeId(), id, oldPrice, product.getRetailPrice().amount(), user.userId(),
                    clock.now()));
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PRICE_CHANGED)
                    .entity("product", id)
                    .change(Map.of("retailPrice", oldPrice.toPlainString()),
                            Map.of("retailPrice", product.getRetailPrice().toString())));
        }
        Map<String, Object> after = snapshot(product);
        Map<String, Object> oldValues = new HashMap<>();
        Map<String, Object> newValues = new HashMap<>();
        after.forEach((key, value) -> {
            if (!key.equals("retailPrice") && !value.equals(before.get(key))) {
                oldValues.put(key, before.get(key));
                newValues.put(key, value);
            }
        });
        if (!newValues.isEmpty()) {
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PRODUCT_UPDATED)
                    .entity("product", id)
                    .change(oldValues, newValues));
        }
        return get(user, id);
    }

    /** Избранное кассы (D-046): до {@value #MAX_FAVORITES} действующих товаров. */
    @Transactional(readOnly = true)
    public List<ProductData> favorites(CurrentUser user) {
        return assemble(user.storeId(), products.favorites(user.storeId()));
    }

    @Transactional
    public ProductData setFavorite(CurrentUser user, long id, boolean favorite, Integer sortOrder) {
        Product product = load(user.storeId(), id);
        if (favorite) {
            if (!product.isActive()) {
                throw new BusinessException(ErrorCode.PRODUCT_ARCHIVED);
            }
            if (sortOrder != null && (sortOrder < 1 || sortOrder > MAX_FAVORITES)) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "sortOrder", Map.of("min", 1, "max", MAX_FAVORITES));
            }
            if (products.countFavoritesExcept(user.storeId(), id) >= MAX_FAVORITES) {
                throw new BusinessException(ErrorCode.FAVORITES_LIMIT, Map.of("max", MAX_FAVORITES));
            }
        }
        products.setFavorite(user.storeId(), id, favorite,
                favorite && sortOrder != null ? sortOrder.shortValue() : null);
        return get(user, id);
    }

    /** Архив освобождает штрихкоды товара (FR-023, FR-034). */
    @Transactional
    public ProductData archive(CurrentUser user, long id) {
        Product product = load(user.storeId(), id);
        // AC-CAT-05: товар с остатком в архив не уходит — сначала продать или списать
        StockSummary summary = stock.summaries(user.storeId(), List.of(id)).getOrDefault(id, StockSummary.EMPTY);
        if (product.isActive() && summary.qtyOnHand().signum() > 0) {
            throw new BusinessException(ErrorCode.PRODUCT_HAS_STOCK, Map.of("qty", summary.qtyOnHand().toPlainString()));
        }
        if (product.isActive()) {
            product.setActive(false, clock.now(), user.userId());
            products.saveAndFlush(product);
            barcodes.setProductActive(user.storeId(), id, false);
            recordStatus(user, id, false);
        }
        return get(user, id);
    }

    /** Восстановление: если штрихкод за это время занял другой товар — BARCODE_DUPLICATE (AC-CATBC-06). */
    @Transactional
    public ProductData restore(CurrentUser user, long id) {
        Product product = load(user.storeId(), id);
        if (!product.isActive()) {
            for (ProductBarcode barcode : barcodes.listForProduct(user.storeId(), id)) {
                ensureFree(user.storeId(), barcode.getBarcode(), "barcode");
            }
            if (product.getCategoryId() != null) {
                categoryRepository.findInStore(user.storeId(), product.getCategoryId())
                        .filter(Category::isActive)
                        .orElseThrow(() -> BusinessException.forField(ErrorCode.CATEGORY_ARCHIVED, "categoryId"));
            }
            product.setActive(true, clock.now(), user.userId());
            products.saveAndFlush(product);
            barcodes.setProductActive(user.storeId(), id, true);
            recordStatus(user, id, true);
        }
        return get(user, id);
    }

    @Transactional
    public ProductData addBarcode(CurrentUser user, long id, String raw) {
        Product product = loadActive(user.storeId(), id);
        String code = Barcodes.validate(raw, "barcode");
        checkLimit(user.storeId(), id);
        addBarcode(user, product, code, "barcode");
        return get(user, id);
    }

    /** FR-036, AC-CATBC-07: внутренний EAN-13, которого ещё нет в магазине. */
    @Transactional
    public ProductData generateBarcode(CurrentUser user, long id) {
        Product product = loadActive(user.storeId(), id);
        checkLimit(user.storeId(), id);
        for (int attempt = 0; attempt < GENERATE_ATTEMPTS; attempt++) {
            String code = Barcodes.generateInternalEan13();
            if (barcodes.activeOwner(user.storeId(), code).isEmpty()) {
                addBarcode(user, product, code, "barcode");
                return get(user, id);
            }
        }
        throw new IllegalStateException("Could not generate a free internal barcode");
    }

    @Transactional
    public ProductData removeBarcode(CurrentUser user, long id, long barcodeId) {
        load(user.storeId(), id);
        ProductBarcode barcode = barcodes.findForProduct(user.storeId(), id, barcodeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        barcodes.delete(barcode);
        barcodes.flush();
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.BARCODE_REMOVED)
                .entity("product", id)
                .change(Map.of("barcode", barcode.getBarcode()), null));
        return get(user, id);
    }

    @Transactional(readOnly = true)
    public List<PriceChange> priceHistory(CurrentUser user, long id) {
        load(user.storeId(), id);
        return prices.listForProduct(user.storeId(), id);
    }

    @Override
    @Transactional
    public void markHasMovements(long storeId, long productId) {
        load(storeId, productId);
        // Без увеличения version: открытая форма товара не должна получать VERSION_CONFLICT из-за прихода
        products.markHasMovements(storeId, productId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductCategory> productCategories(long storeId) {
        Map<Long, String> names = categoryRepository.listAll(storeId).stream()
                .collect(Collectors.toMap(c -> c.getId(), c -> c.getName()));
        Map<Long, ProductCategory> result = new java.util.HashMap<>();
        for (Object[] row : products.categoryIds(storeId)) {
            Long categoryId = (Long) row[1];
            result.put((Long) row[0], new ProductCategory(categoryId, categoryId == null ? null : names.get(categoryId)));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductSnapshot> snapshots(long storeId, java.util.Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return products.findAllInStore(storeId, productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> new ProductSnapshot(p.getId(), p.getCode(), p.getName(),
                        p.getUnit().name(), p.isTrackExpiry(), p.getShelfLifeDays(), p.isActive(), p.getRetailPrice().amount())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> activeProductIds(long storeId, Long categoryId) {
        if (categoryId == null) {
            return products.activeIds(storeId);
        }
        categories.requireActive(storeId, categoryId, "categoryId");
        java.util.Set<Long> scope = new java.util.LinkedHashSet<>();
        java.util.ArrayDeque<Long> pending = new java.util.ArrayDeque<>(List.of(categoryId));
        while (!pending.isEmpty()) {
            Long next = pending.poll();
            if (scope.add(next)) {
                pending.addAll(categoryRepository.activeChildIds(storeId, next));
            }
        }
        return products.activeIdsInCategories(storeId, scope);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReplenishmentProduct> replenishmentProducts(long storeId) {
        return replenishment.active(storeId);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<ReplenishmentProduct> replenishmentProduct(long storeId, long productId) {
        return replenishment.one(storeId, productId);
    }

    @Override
    @Transactional
    public void updateReplenishment(long storeId, long userId, long productId, ReplenishmentParams params) {
        Product product = load(storeId, productId);
        ReplenishmentProduct before = replenishment.one(storeId, productId).orElseThrow();
        product.setReplenishment(params.preferredSupplierId(), params.safetyDays(), params.orderMultiple(),
                params.minOrderQty(), clock.now(), userId);
        products.saveAndFlush(product);
        audit.record(AuditEvent.of(storeId, userId, AuditEventTypes.PRODUCT_UPDATED)
                .entity("product", productId)
                .change(replenishmentValues(before.preferredSupplierId(), before.safetyDays(), before.orderMultiple(),
                                before.minOrderQty()),
                        replenishmentValues(params.preferredSupplierId(), params.safetyDays(),
                                params.orderMultiple(), params.minOrderQty())));
    }

    @Override
    @Transactional
    public void setPreferredSupplierIfMissing(long storeId, long userId, long productId, long supplierId) {
        ReplenishmentProduct current = replenishment.one(storeId, productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (current.preferredSupplierId() == null) {
            updateReplenishment(storeId, userId, productId, new ReplenishmentParams(supplierId, current.safetyDays(),
                    current.orderMultiple(), current.minOrderQty()));
        }
    }

    private static Map<String, Object> replenishmentValues(Long supplierId, Integer safetyDays, BigDecimal multiple,
                                                           BigDecimal minOrder) {
        Map<String, Object> values = new HashMap<>();
        values.put("preferredSupplierId", supplierId == null ? "" : supplierId);
        values.put("safetyDays", safetyDays == null ? "" : safetyDays);
        values.put("orderMultiple", multiple == null ? "" : multiple.toPlainString());
        values.put("minOrderQty", minOrder == null ? "" : minOrder.toPlainString());
        return values;
    }

    static String normalize(String text) {
        return Product.normalize(text);
    }

    static Integer parseCode(String text) {
        if (text.isEmpty() || text.length() > 9 || !text.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return Integer.parseInt(text);
    }

    private List<String> validateBarcodes(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        if (raw.size() > Barcodes.MAX_PER_PRODUCT) {
            throw BusinessException.forField(ErrorCode.BARCODE_LIMIT, "barcodes",
                    Map.of("limit", Barcodes.MAX_PER_PRODUCT));
        }
        Set<String> unique = new LinkedHashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            unique.add(Barcodes.validate(raw.get(i), "barcodes[" + i + "]"));
        }
        return new ArrayList<>(unique);
    }

    private void checkLimit(long storeId, long productId) {
        if (barcodes.listForProduct(storeId, productId).size() >= Barcodes.MAX_PER_PRODUCT) {
            throw BusinessException.forField(ErrorCode.BARCODE_LIMIT, "barcode", Map.of("limit", Barcodes.MAX_PER_PRODUCT));
        }
    }

    private void addBarcode(CurrentUser user, Product product, String code, String field) {
        long storeId = user.storeId();
        ensureFree(storeId, code, field);
        if (barcodes.listForProduct(storeId, product.getId()).stream().anyMatch(b -> b.getBarcode().equals(code))) {
            return;
        }
        barcodes.save(ProductBarcode.of(storeId, product.getId(), code, clock.now()));
        audit.record(AuditEvent.of(storeId, user.userId(), AuditEventTypes.BARCODE_ADDED)
                .entity("product", product.getId())
                .change(null, Map.of("barcode", code)));
    }

    /** AC-CATBC-01: ошибка называет товар, у которого уже есть этот штрихкод. */
    private void ensureFree(long storeId, String code, String field) {
        barcodes.activeOwner(storeId, code).ifPresent(ownerId -> {
            String name = products.findInStore(storeId, ownerId).map(Product::getName).orElse("");
            throw BusinessException.forField(ErrorCode.BARCODE_DUPLICATE, field,
                    Map.of("productId", ownerId, "productName", name));
        });
    }

    private void recordStatus(CurrentUser user, long id, boolean active) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PRODUCT_STATUS_CHANGED)
                .entity("product", id)
                .change(Map.of("active", !active), Map.of("active", active)));
    }

    private Product load(long storeId, long id) {
        return products.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private Product loadActive(long storeId, long id) {
        Product product = load(storeId, id);
        if (!product.isActive()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return product;
    }

    private List<ProductData> assemble(long storeId, List<Product> items) {
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> ids = items.stream().map(Product::getId).toList();
        Map<Long, List<ProductBarcode>> byProduct = barcodes.listForProducts(storeId, ids).stream()
                .collect(Collectors.groupingBy(ProductBarcode::getProductId));
        Map<Long, Category> categoryById = categoryRepository.listAll(storeId).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        Map<Long, StockSummary> stockById = stock.summaries(storeId, ids);
        return items.stream()
                .map(p -> new ProductData(p, p.getCategoryId() == null ? null : categoryById.get(p.getCategoryId()),
                        byProduct.getOrDefault(p.getId(), List.of()), stockById.getOrDefault(p.getId(), StockSummary.EMPTY)))
                .toList();
    }

    private static Map<String, Object> snapshot(Product product) {
        Map<String, Object> map = new HashMap<>();
        map.put("name", product.getName());
        map.put("categoryId", product.getCategoryId() == null ? "" : product.getCategoryId());
        map.put("unit", product.getUnit().name());
        map.put("retailPrice", product.getRetailPrice().toString());
        map.put("trackExpiry", product.isTrackExpiry());
        map.put("shelfLifeDays", product.getShelfLifeDays() == null ? "" : product.getShelfLifeDays());
        return map;
    }
}
