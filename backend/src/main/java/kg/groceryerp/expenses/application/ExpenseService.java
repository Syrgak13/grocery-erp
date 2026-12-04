package kg.groceryerp.expenses.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import kg.groceryerp.expenses.api.ExpenseFigures;
import kg.groceryerp.expenses.domain.CategoryTotal;
import kg.groceryerp.expenses.domain.Expense;
import kg.groceryerp.expenses.domain.ExpenseCategory;
import kg.groceryerp.expenses.domain.ExpenseDetails;
import kg.groceryerp.expenses.domain.ExpensePaymentMethod;
import kg.groceryerp.expenses.persistence.ExpenseCategoryRepository;
import kg.groceryerp.expenses.persistence.ExpenseRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.time.ReportPeriod;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Расходы (FR-161, FR-163, FR-164): запись, изменение и мягкое удаление с аудитом, итоги по категориям. */
@Service
public class ExpenseService implements ExpenseFigures {

    public static final BigDecimal MAX_AMOUNT = new BigDecimal("10000000.00");
    public static final int COMMENT_MAX = 500;

    /** Поля запроса до разбора. */
    public record Input(LocalDate expenseDate, Long categoryId, String amount, ExpensePaymentMethod paymentMethod,
                        String comment) {
    }

    /** Страница расходов и итоги по всему фильтру (не только по странице). */
    public record Listing(ReportPeriod period, Page<Expense> page, List<CategoryAmount> totals, BigDecimal total,
                          Map<Long, String> categoryNames) {
    }

    private final ExpenseRepository expenses;
    private final ExpenseCategoryRepository categories;
    private final AuditLog audit;
    private final BusinessClock clock;

    public ExpenseService(ExpenseRepository expenses, ExpenseCategoryRepository categories, AuditLog audit,
                          BusinessClock clock) {
        this.expenses = expenses;
        this.categories = categories;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Listing list(CurrentUser user, LocalDate from, LocalDate to, Long categoryId, int page, int size) {
        ReportPeriod period = ReportPeriod.resolve(from, to, clock.today());
        long category = categoryId == null ? 0 : categoryId;
        Page<Expense> result = expenses.search(user.storeId(), period.from(), period.to(), category,
                PageRequest.of(page, size));
        Map<Long, String> names = categoryNames(user.storeId());
        List<CategoryAmount> totals = named(expenses.totals(user.storeId(), period.from(), period.to(), category), names);
        BigDecimal total = totals.stream().map(CategoryAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Listing(period, result, totals, total, names);
    }

    @Transactional
    public Expense create(CurrentUser user, Input input) {
        ExpenseDetails details = validate(user.storeId(), input, null);
        Expense expense = expenses.saveAndFlush(Expense.create(user.storeId(), user.userId(), details, clock.now()));
        record(user, expense, null, expense.auditValues());
        return expense;
    }

    /** AC-EXPN-03: в журнале старое и новое значение, пользователь и время. */
    @Transactional
    public Expense update(CurrentUser user, long id, Input input, long version) {
        Expense expense = load(user.storeId(), id);
        if (expense.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        ExpenseDetails details = validate(user.storeId(), input, expense.getCategoryId());
        Map<String, Object> before = expense.auditValues();
        expense.update(details, clock.now());
        expenses.saveAndFlush(expense);
        record(user, expense, before, expense.auditValues());
        return expense;
    }

    @Transactional
    public void delete(CurrentUser user, long id) {
        Expense expense = load(user.storeId(), id);
        Map<String, Object> before = expense.auditValues();
        expense.delete(user.userId(), clock.now());
        expenses.saveAndFlush(expense);
        record(user, expense, before, Map.of("deleted", true));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryAmount> totalsByCategory(long storeId, LocalDate from, LocalDate to) {
        return named(expenses.totals(storeId, from, to, 0), categoryNames(storeId));
    }

    public Map<Long, String> categoryNames(long storeId) {
        return categories.list(storeId).stream()
                .collect(Collectors.toMap(ExpenseCategory::getId, ExpenseCategory::getName));
    }

    private static List<CategoryAmount> named(List<CategoryTotal> totals, Map<Long, String> names) {
        return totals.stream()
                .map(t -> new CategoryAmount(t.categoryId(), names.getOrDefault(t.categoryId(), ""), t.amount()))
                .sorted(Comparator.comparing(CategoryAmount::amount).reversed()
                        .thenComparing(CategoryAmount::name))
                .toList();
    }

    /**
     * Проверка полей (AC-EXPN-01): сумма > 0 и ≤ 10 000 000,00 с 2 знаками, дата не позже сегодня, категория
     * своего магазина и не в архиве (кроме уже стоящей у изменяемого расхода).
     */
    private ExpenseDetails validate(long storeId, Input input, Long currentCategoryId) {
        if (input.expenseDate() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "expenseDate");
        }
        if (input.expenseDate().isAfter(clock.today())) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "expenseDate");
        }
        if (input.categoryId() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "categoryId");
        }
        if (input.paymentMethod() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "paymentMethod");
        }
        BigDecimal amount = DecimalInput.parse(input.amount(), 2, 2, ErrorCode.VALIDATION_AMOUNT, "amount");
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_AMOUNT, "amount", Map.of("max", MAX_AMOUNT.toPlainString()));
        }
        String comment = input.comment() == null || input.comment().isBlank() ? null : input.comment().strip();
        if (comment != null && comment.length() > COMMENT_MAX) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "comment", Map.of("max", COMMENT_MAX));
        }
        ExpenseCategory category = categories.findInStore(storeId, input.categoryId())
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "categoryId"));
        if (!category.isActive() && !category.getId().equals(currentCategoryId)) {
            throw BusinessException.forField(ErrorCode.CATEGORY_ARCHIVED, "categoryId");
        }
        return new ExpenseDetails(input.expenseDate(), category.getId(), amount, input.paymentMethod(), comment);
    }

    private Expense load(long storeId, long id) {
        return expenses.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void record(CurrentUser user, Expense expense, Map<String, Object> before, Map<String, Object> after) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.EXPENSE_CHANGED)
                .entity("expense", expense.getId()).change(before, after));
    }
}
