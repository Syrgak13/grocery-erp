package kg.groceryerp.expenses.domain;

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
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Расход (FR-161, FR-163). В отличие от документов движения — изменяемая запись (BR-114): изменение и
 * удаление пишутся в аудит со старым и новым значением, удаление мягкое.
 */
@Entity
@Table(name = "expense")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false)
    private LocalDate expenseDate;

    @Column(nullable = false)
    private long categoryId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExpensePaymentMethod paymentMethod;

    private String comment;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant deletedAt;
    private Long deletedBy;

    /** Шаблон, по которому ночная задача создала расход (FR-166), или {@code null}. */
    @Column(updatable = false)
    private Long recurringExpenseId;

    @Version
    private long version;

    protected Expense() {
    }

    public static Expense create(long storeId, long userId, ExpenseDetails details, Instant now) {
        Expense expense = new Expense();
        expense.storeId = storeId;
        expense.createdBy = userId;
        expense.createdAt = now;
        expense.apply(details, now);
        return expense;
    }

    /** Расход по шаблону: автор — тот, кто создал шаблон (FR-166). */
    public static Expense fromTemplate(RecurringExpense template, LocalDate date, Instant now) {
        Expense expense = create(template.getStoreId(), template.getCreatedBy(), new ExpenseDetails(date,
                template.getCategoryId(), template.getAmount(), template.getPaymentMethod(), template.getComment()), now);
        expense.recurringExpenseId = template.getId();
        return expense;
    }

    public Long getRecurringExpenseId() {
        return recurringExpenseId;
    }

    public void update(ExpenseDetails details, Instant now) {
        apply(details, now);
    }

    private void apply(ExpenseDetails details, Instant now) {
        expenseDate = details.expenseDate();
        categoryId = details.categoryId();
        amount = details.amount();
        paymentMethod = details.paymentMethod();
        comment = details.comment();
        updatedAt = now;
    }

    public void delete(long userId, Instant now) {
        deletedAt = now;
        deletedBy = userId;
        updatedAt = now;
    }

    /** Значения для журнала аудита (AC-EXPN-03). */
    public Map<String, Object> auditValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("expenseDate", expenseDate.toString());
        values.put("categoryId", categoryId);
        values.put("amount", amount.toPlainString());
        values.put("paymentMethod", paymentMethod.name());
        values.put("comment", comment);
        return values;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public LocalDate getExpenseDate() {
        return expenseDate;
    }

    public long getCategoryId() {
        return categoryId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public ExpensePaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public String getComment() {
        return comment;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
