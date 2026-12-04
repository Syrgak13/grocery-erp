package kg.groceryerp.expenses.application;

import java.util.List;
import java.util.Map;
import kg.groceryerp.expenses.domain.ExpenseCategory;
import kg.groceryerp.expenses.persistence.ExpenseCategoryRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreRegistered;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Категории расходов (FR-162, AC-EXPN-05). */
@Service
public class ExpenseCategoryService {

    private final ExpenseCategoryRepository categories;
    private final AuditLog audit;
    private final BusinessClock clock;

    public ExpenseCategoryService(ExpenseCategoryRepository categories, AuditLog audit, BusinessClock clock) {
        this.categories = categories;
        this.audit = audit;
        this.clock = clock;
    }

    /** Стандартные категории нового магазина — в транзакции регистрации (D-060). */
    @EventListener
    @Transactional
    public void onStoreRegistered(StoreRegistered event) {
        for (String name : ExpenseCategory.STANDARD) {
            categories.saveAndFlush(ExpenseCategory.standard(event.storeId(), name, clock.now()));
        }
    }

    @Transactional(readOnly = true)
    public List<ExpenseCategory> list(CurrentUser user) {
        return categories.list(user.storeId());
    }

    @Transactional
    public ExpenseCategory create(CurrentUser user, String name) {
        String value = ExpenseCategory.normalize(name);
        requireFreeName(user.storeId(), value, 0);
        ExpenseCategory category = categories.saveAndFlush(ExpenseCategory.custom(user.storeId(), value, clock.now()));
        record(user, category, "CREATED", null);
        return category;
    }

    /** Переименовать или вернуть из архива свою категорию; стандартную — {@code EXPENSE_CATEGORY_SYSTEM}. */
    @Transactional
    public ExpenseCategory update(CurrentUser user, long id, String name, Boolean active, long version) {
        ExpenseCategory category = load(user.storeId(), id);
        if (category.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        String before = category.getName();
        if (name != null) {
            String value = ExpenseCategory.normalize(name);
            requireFreeName(user.storeId(), value, id);
            category.rename(value, clock.now());
        }
        if (active != null && active != category.isActive()) {
            category.setActive(active, clock.now());
        }
        categories.saveAndFlush(category);
        record(user, category, "UPDATED", before);
        return category;
    }

    /** «Удалить» свою категорию — убрать в архив: прошлые расходы её сохраняют, в новых её не выбрать. */
    @Transactional
    public ExpenseCategory archive(CurrentUser user, long id) {
        ExpenseCategory category = load(user.storeId(), id);
        category.setActive(false, clock.now());
        categories.saveAndFlush(category);
        record(user, category, "ARCHIVED", null);
        return category;
    }

    ExpenseCategory load(long storeId, long id) {
        return categories.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void requireFreeName(long storeId, String name, long exceptId) {
        if (categories.nameTaken(storeId, name, exceptId)) {
            throw BusinessException.forField(ErrorCode.CATEGORY_NAME_TAKEN, "name");
        }
    }

    private void record(CurrentUser user, ExpenseCategory category, String action, String oldName) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.EXPENSE_CATEGORY_CHANGED)
                .entity("expense_category", category.getId())
                .change(oldName == null ? null : Map.of("name", oldName),
                        Map.of("action", action, "name", category.getName(), "active", category.isActive())));
    }
}
