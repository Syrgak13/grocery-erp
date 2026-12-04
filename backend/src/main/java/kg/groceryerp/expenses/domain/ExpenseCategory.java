package kg.groceryerp.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Категория расходов (FR-162). Стандартные создаются при регистрации магазина и не меняются и не удаляются
 * (AC-EXPN-05); свою категорию OWNER переименовывает или убирает в архив — прошлые расходы её сохраняют.
 */
@Entity
@Table(name = "expense_category")
public class ExpenseCategory {

    /** Стандартные категории (D-060). */
    public static final List<String> STANDARD = List.of(
            "Аренда", "Зарплата", "Коммунальные услуги", "Транспорт", "Налоги и сборы", "Прочее");

    public static final int NAME_MAX = 60;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, updatable = false)
    private boolean system;

    private boolean active;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected ExpenseCategory() {
    }

    public static ExpenseCategory standard(long storeId, String name, Instant now) {
        ExpenseCategory category = create(storeId, name, now);
        category.system = true;
        return category;
    }

    public static ExpenseCategory custom(long storeId, String name, Instant now) {
        return create(storeId, normalize(name), now);
    }

    private static ExpenseCategory create(long storeId, String name, Instant now) {
        ExpenseCategory category = new ExpenseCategory();
        category.storeId = storeId;
        category.name = name;
        category.active = true;
        category.createdAt = now;
        category.updatedAt = now;
        return category;
    }

    public void rename(String newName, Instant now) {
        requireCustom();
        name = normalize(newName);
        updatedAt = now;
    }

    public void setActive(boolean value, Instant now) {
        requireCustom();
        active = value;
        updatedAt = now;
    }

    private void requireCustom() {
        if (system) {
            throw new BusinessException(ErrorCode.EXPENSE_CATEGORY_SYSTEM);
        }
    }

    /** Название обязательно, 1–60 символов после обрезки пробелов. */
    public static String normalize(String name) {
        if (name == null || name.isBlank()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "name");
        }
        String value = name.strip();
        if (value.length() > NAME_MAX) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "name", java.util.Map.of("max", NAME_MAX));
        }
        return value;
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public String getName() {
        return name;
    }

    public boolean isSystem() {
        return system;
    }

    public boolean isActive() {
        return active;
    }

    public long getVersion() {
        return version;
    }
}
