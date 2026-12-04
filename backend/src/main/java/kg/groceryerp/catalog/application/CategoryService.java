package kg.groceryerp.catalog.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.domain.Category;
import kg.groceryerp.catalog.persistence.CategoryRepository;
import kg.groceryerp.catalog.persistence.ProductRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Категории (FR-031, FR-032, FR-038): два уровня, уникальные имена соседей, архив только пустых. */
@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final ProductRepository products;
    private final AuditLog audit;
    private final BusinessClock clock;

    public CategoryService(CategoryRepository categories, ProductRepository products, AuditLog audit, BusinessClock clock) {
        this.categories = categories;
        this.products = products;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Category> list(CurrentUser user) {
        return categories.listActive(user.storeId());
    }

    @Transactional
    public Category create(CurrentUser user, Long parentId, String name) {
        String clean = name.strip();
        checkParent(user.storeId(), parentId, null);
        checkName(user.storeId(), parentId, clean, -1);
        Category saved = categories.saveAndFlush(Category.create(user.storeId(), parentId, clean, clock.now()));
        record(user, saved, null, Map.of("name", clean, "parentId", parentId == null ? "" : parentId));
        return saved;
    }

    @Transactional
    public Category update(CurrentUser user, long id, Long parentId, String name, long version) {
        Category category = load(user.storeId(), id);
        if (category.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        String clean = name.strip();
        checkParent(user.storeId(), parentId, category);
        checkName(user.storeId(), parentId, clean, id);
        Map<String, Object> before = Map.of("name", category.getName(),
                "parentId", category.getParentId() == null ? "" : category.getParentId());
        category.update(parentId, clean, clock.now());
        Category saved = categories.saveAndFlush(category);
        record(user, saved, before, Map.of("name", clean, "parentId", parentId == null ? "" : parentId));
        return saved;
    }

    /** FR-032: нельзя архивировать категорию с активными товарами или подкатегориями. */
    @Transactional
    public void archive(CurrentUser user, long id) {
        Category category = load(user.storeId(), id);
        if (!category.isActive()) {
            return;
        }
        if (!categories.activeChildIds(user.storeId(), id).isEmpty()
                || products.anyActiveInCategories(user.storeId(), List.of(id))) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_EMPTY);
        }
        category.archive(clock.now());
        categories.saveAndFlush(category);
        record(user, category, Map.of("active", true), Map.of("active", false));
    }

    /** Категория и её подкатегории — для фильтра списка товаров (FR-038, AC-CATBC-08). */
    @Transactional(readOnly = true)
    public List<Long> withChildren(long storeId, long id) {
        load(storeId, id);
        List<Long> ids = new ArrayList<>();
        ids.add(id);
        ids.addAll(categories.activeChildIds(storeId, id));
        return ids;
    }

    /** Категория товара должна существовать в магазине и быть активной. */
    @Transactional(readOnly = true)
    public void requireActive(long storeId, Long id, String field) {
        if (id == null) {
            return;
        }
        Category category = categories.findInStore(storeId, id)
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, field));
        if (!category.isActive()) {
            throw BusinessException.forField(ErrorCode.CATEGORY_ARCHIVED, field);
        }
    }

    private void checkParent(long storeId, Long parentId, Category self) {
        if (parentId == null) {
            return;
        }
        if (self != null && parentId.equals(self.getId())) {
            throw BusinessException.forField(ErrorCode.CATEGORY_DEPTH, "parentId");
        }
        Category parent = categories.findInStore(storeId, parentId)
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "parentId"));
        if (!parent.isActive()) {
            throw BusinessException.forField(ErrorCode.CATEGORY_ARCHIVED, "parentId");
        }
        // AC-CATBC-04: у родителя не может быть своего родителя, а у переносимой категории — детей
        if (parent.getParentId() != null
                || (self != null && !categories.activeChildIds(storeId, self.getId()).isEmpty())) {
            throw BusinessException.forField(ErrorCode.CATEGORY_DEPTH, "parentId");
        }
    }

    private void checkName(long storeId, Long parentId, String name, long exceptId) {
        if (name.isEmpty() || name.length() > 80) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "name");
        }
        if (categories.siblingNameTaken(storeId, parentId, name, exceptId)) {
            throw BusinessException.forField(ErrorCode.CATEGORY_NAME_TAKEN, "name");
        }
    }

    private Category load(long storeId, long id) {
        return categories.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void record(CurrentUser user, Category category, Map<String, Object> before, Map<String, Object> after) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.CATEGORY_CHANGED)
                .entity("category", category.getId())
                .change(before, after));
    }
}
