package kg.groceryerp.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.Money;

/**
 * Товар (FR-021–FR-026, DATABASE §3.3). Цена хранится как numeric(14,2); в коде — {@link Money}.
 * Единицу нельзя изменить после первого движения склада (FR-030): флаг ставит модуль inventory.
 */
@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private int code;

    @Column(nullable = false)
    private String name;

    /** Нормализованное название для поиска: нижний регистр, «ё» → «е» (D-056). */
    private String searchName;

    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Unit unit;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal retailPrice;

    private boolean trackExpiry;

    private Short shelfLifeDays;

    private Long preferredSupplierId;
    private Short safetyDays;
    @Column(precision = 12, scale = 3)
    private BigDecimal orderMultiple;
    @Column(precision = 12, scale = 3)
    private BigDecimal minOrderQty;

    private boolean hasMovements;

    private boolean active;

    /** Кнопка избранного на кассе (D-046) и её место 1–24; меняется только запросом избранного. */
    private boolean posFavorite;
    private Short posSortOrder;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(updatable = false)
    private Long createdBy;
    @Column(nullable = false)
    private Instant updatedAt;
    private Long updatedBy;

    @Version
    private long version;

    protected Product() {
    }

    public static Product create(long storeId, int code, ProductDetails details, Instant now, long userId) {
        Product product = new Product();
        product.storeId = storeId;
        product.code = code;
        product.active = true;
        product.createdAt = now;
        product.createdBy = userId;
        product.apply(details, now, userId);
        return product;
    }

    /** Изменение карточки; возвращает true, если изменилась цена (для истории цен и аудита). */
    public boolean update(ProductDetails details, Instant now, long userId) {
        if (hasMovements && details.unit() != unit) {
            throw BusinessException.forField(ErrorCode.UNIT_LOCKED, "unit");
        }
        boolean priceChanged = retailPrice.compareTo(details.retailPrice().amount()) != 0;
        apply(details, now, userId);
        return priceChanged;
    }

    private void apply(ProductDetails details, Instant now, long userId) {
        details.validate();
        name = details.name();
        searchName = normalize(name);
        categoryId = details.categoryId();
        unit = details.unit();
        retailPrice = details.retailPrice().amount();
        trackExpiry = details.trackExpiry();
        shelfLifeDays = details.shelfLifeDays() == null ? null : details.shelfLifeDays().shortValue();
        updatedAt = now;
        updatedBy = userId;
    }

    /** Параметры пополнения (FR-028); проверены вызывающим. */
    public void setReplenishment(Long preferredSupplierId, Integer safetyDays, BigDecimal orderMultiple,
                                 BigDecimal minOrderQty, Instant now, long userId) {
        this.preferredSupplierId = preferredSupplierId;
        this.safetyDays = safetyDays == null ? null : safetyDays.shortValue();
        this.orderMultiple = orderMultiple;
        this.minOrderQty = minOrderQty;
        this.updatedAt = now;
        this.updatedBy = userId;
    }

    public Long getPreferredSupplierId() {
        return preferredSupplierId;
    }

    public void setActive(boolean active, Instant now, long userId) {
        this.active = active;
        this.updatedAt = now;
        this.updatedBy = userId;
    }

    /** Нижний регистр и «ё» → «е» в Java, а не в PostgreSQL: lower() зависит от локали базы. */
    public static String normalize(String text) {
        return text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public int getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public Unit getUnit() {
        return unit;
    }

    public Money getRetailPrice() {
        return Money.of(retailPrice);
    }

    public boolean isTrackExpiry() {
        return trackExpiry;
    }

    public Integer getShelfLifeDays() {
        return shelfLifeDays == null ? null : shelfLifeDays.intValue();
    }

    public boolean isHasMovements() {
        return hasMovements;
    }

    public boolean isPosFavorite() {
        return posFavorite;
    }

    public Integer getPosSortOrder() {
        return posSortOrder == null ? null : posSortOrder.intValue();
    }

    public boolean isActive() {
        return active;
    }

    public long getVersion() {
        return version;
    }
}
