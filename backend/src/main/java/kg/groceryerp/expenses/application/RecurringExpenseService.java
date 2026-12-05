package kg.groceryerp.expenses.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expenses.domain.Expense;
import kg.groceryerp.expenses.domain.ExpenseCategory;
import kg.groceryerp.expenses.domain.ExpensePaymentMethod;
import kg.groceryerp.expenses.domain.RecurringExpense;
import kg.groceryerp.expenses.persistence.ExpenseCategoryRepository;
import kg.groceryerp.expenses.persistence.ExpenseRepository;
import kg.groceryerp.expenses.persistence.RecurringExpenseRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Повторяющиеся расходы (FR-166, AC-EXPN-06): шаблоны OWNER и ночная задача 00:10 Asia/Bishkek, которая создаёт
 * расход за месяц. Повтор задачи не создаёт дубль: шаблоны блокируются, месяц отмечается в шаблоне, а
 * уникальный индекс {@code uq_expense_recurring_month} — последняя защита.
 */
@Service
public class RecurringExpenseService {

    private static final Logger log = LoggerFactory.getLogger(RecurringExpenseService.class);

    /** Поля запроса до разбора. */
    public record Input(Long categoryId, String amount, ExpensePaymentMethod paymentMethod, Integer dayOfMonth,
                        String comment, Boolean active) {
    }

    private final RecurringExpenseRepository templates;
    private final ExpenseRepository expenses;
    private final ExpenseCategoryRepository categories;
    private final StoreDirectory stores;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final TransactionTemplate tx;

    public RecurringExpenseService(RecurringExpenseRepository templates, ExpenseRepository expenses,
                                   ExpenseCategoryRepository categories, StoreDirectory stores, AuditLog audit,
                                   BusinessClock clock, TransactionTemplate tx) {
        this.templates = templates;
        this.expenses = expenses;
        this.categories = categories;
        this.stores = stores;
        this.audit = audit;
        this.clock = clock;
        this.tx = tx;
    }

    @Transactional(readOnly = true)
    public List<RecurringExpense> list(CurrentUser user) {
        return templates.list(user.storeId());
    }

    @Transactional
    public RecurringExpense create(CurrentUser user, Input input) {
        var details = validate(user.storeId(), input, null);
        RecurringExpense template = templates.saveAndFlush(
                RecurringExpense.create(user.storeId(), user.userId(), details, clock.today(), clock.now()));
        record(user, template, null, template.auditValues());
        return template;
    }

    @Transactional
    public RecurringExpense update(CurrentUser user, long id, Input input, long version) {
        RecurringExpense template = load(user.storeId(), id);
        if (template.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        var details = validate(user.storeId(), input, template.getCategoryId());
        Map<String, Object> before = template.auditValues();
        template.update(details, input.active() == null || input.active(), clock.now());
        templates.saveAndFlush(template);
        record(user, template, before, template.auditValues());
        return template;
    }

    /** Шаблон не удаляется (на него ссылаются созданные расходы), а выключается. */
    @Transactional
    public void deactivate(CurrentUser user, long id) {
        RecurringExpense template = load(user.storeId(), id);
        if (!template.isActive()) {
            return;
        }
        Map<String, Object> before = template.auditValues();
        template.deactivate(clock.now());
        templates.saveAndFlush(template);
        record(user, template, before, template.auditValues());
    }

    /** Каждую ночь в 00:10 по Бишкеку, по каждому магазину отдельной транзакцией. */
    @Scheduled(cron = "${app.recurring-expenses.cron:0 10 0 * * *}", zone = "Asia/Bishkek")
    public void nightly() {
        for (Long storeId : stores.activeStoreIds()) {
            try {
                Integer created = tx.execute(status -> generate(storeId));
                if (created != null && created > 0) {
                    log.info("Recurring expenses for store {}: {} created", storeId, created);
                }
            } catch (RuntimeException e) {
                log.error("Recurring expenses failed for store {}", storeId, e);
            }
        }
    }

    /** Создаёт расходы магазина, срок которых наступил в текущем месяце; возвращает их число. */
    int generate(long storeId) {
        LocalDate today = clock.today();
        Instant now = clock.now();
        int created = 0;
        for (RecurringExpense template : templates.lockActive(storeId)) {
            LocalDate date = template.dueOn(today);
            if (date == null) {
                continue;
            }
            Expense expense = expenses.saveAndFlush(Expense.fromTemplate(template, date, now));
            template.markGenerated(date, now);
            templates.saveAndFlush(template);
            audit.record(AuditEvent.of(storeId, null, AuditEventTypes.EXPENSE_CHANGED)
                    .entity("expense", expense.getId())
                    .change(null, Map.of("recurringExpenseId", template.getId(), "expenseDate", date.toString(),
                            "amount", template.getAmount().toPlainString())));
            created++;
        }
        return created;
    }

    private RecurringExpense.Details validate(long storeId, Input input, Long currentCategoryId) {
        if (input.categoryId() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "categoryId");
        }
        if (input.paymentMethod() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "paymentMethod");
        }
        if (input.dayOfMonth() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "dayOfMonth");
        }
        if (input.dayOfMonth() < 1 || input.dayOfMonth() > 28) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "dayOfMonth", Map.of("min", 1, "max", 28));
        }
        BigDecimal amount = DecimalInput.parse(input.amount(), 2, 2, ErrorCode.VALIDATION_AMOUNT, "amount");
        if (amount.signum() <= 0 || amount.compareTo(ExpenseService.MAX_AMOUNT) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_AMOUNT, "amount",
                    Map.of("max", ExpenseService.MAX_AMOUNT.toPlainString()));
        }
        String comment = input.comment() == null || input.comment().isBlank() ? null : input.comment().strip();
        if (comment != null && comment.length() > ExpenseService.COMMENT_MAX) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "comment",
                    Map.of("max", ExpenseService.COMMENT_MAX));
        }
        ExpenseCategory category = categories.findInStore(storeId, input.categoryId())
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "categoryId"));
        if (!category.isActive() && !category.getId().equals(currentCategoryId)) {
            throw BusinessException.forField(ErrorCode.CATEGORY_ARCHIVED, "categoryId");
        }
        return new RecurringExpense.Details(category.getId(), amount, input.paymentMethod(), input.dayOfMonth(), comment);
    }

    private RecurringExpense load(long storeId, long id) {
        return templates.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void record(CurrentUser user, RecurringExpense template, Map<String, Object> before,
                        Map<String, Object> after) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.RECURRING_EXPENSE_CHANGED)
                .entity("recurring_expense", template.getId()).change(before, after));
    }
}
