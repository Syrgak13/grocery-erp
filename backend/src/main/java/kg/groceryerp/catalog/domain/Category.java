package kg.groceryerp.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/** Категория товаров (FR-031): не больше двух уровней — категория и подкатегория. */
@Entity
@Table(name = "category")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    private Long parentId;

    @Column(nullable = false)
    private String name;

    private boolean active;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Category() {
    }

    public static Category create(long storeId, Long parentId, String name, Instant now) {
        Category category = new Category();
        category.storeId = storeId;
        category.parentId = parentId;
        category.name = name;
        category.active = true;
        category.createdAt = now;
        category.updatedAt = now;
        return category;
    }

    public void update(Long parentId, String name, Instant now) {
        this.parentId = parentId;
        this.name = name;
        this.updatedAt = now;
    }

    public void archive(Instant now) {
        this.active = false;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public Long getParentId() {
        return parentId;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public long getVersion() {
        return version;
    }
}
