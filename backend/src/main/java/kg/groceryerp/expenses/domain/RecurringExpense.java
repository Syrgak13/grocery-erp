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
 * Шаблон повторяющегося расхода (FR-166): каждый месяц в {@code dayOfMonth} (1–28) ночная задача создаёт расход.
 * {@code lastGeneratedFor} — дата последнего созданного расхода; месяц, в котором он уже есть, пропускается.
 */
@Entity
@Table(name = "recurring_expense")
public class RecurringExpense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false)
    private long categoryId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExpensePaymentMethod paymentMethod;

    @Column(nullable = false)
    private short dayOfMonth;

    private String comment;

    @Column(nullable = false)
    private boolean active;

    private LocalDate lastGeneratedFor;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected RecurringExpense() {
    }

    /**
     * Новый шаблон. Если день этого месяца уже наступил, текущий месяц считается пройденным: расход задним числом
     * не создаётся, первый — в следующем месяце (D-064).
     */
    public static RecurringExpense create(long storeId, long userId, Details details, LocalDate today, Instant now) {
        RecurringExpense template = new RecurringExpense();
        template.storeId = storeId;
        template.createdBy = userId;
        template.createdAt = now;
        template.active = true;
        template.apply(details, now);
        if (details.dayOfMonth() <= today.getDayOfMonth()) {
            template.lastGeneratedFor = today.withDayOfMonth(details.dayOfMonth());
        }
        return template;
    }

    public void update(Details details, boolean active, Instant now) {
        apply(details, now);
        this.active = active;
    }

    private void apply(Details details, Instant now) {
        this.categoryId = details.categoryId();
        this.amount = details.amount();
        this.paymentMethod = details.paymentMethod();
        this.dayOfMonth = (short) details.dayOfMonth();
        this.comment = details.comment();
        this.updatedAt = now;
    }

    /** Дата расхода за месяц {@code today}, если он должен быть создан сейчас, иначе {@code null}. */
    public LocalDate dueOn(LocalDate today) {
        if (!active || today.getDayOfMonth() < dayOfMonth) {
            return null;
        }
        LocalDate date = today.withDayOfMonth(dayOfMonth);
        if (lastGeneratedFor != null && !lastGeneratedFor.withDayOfMonth(1).isBefore(date.withDayOfMonth(1))) {
            return null;
        }
        return date;
    }

    public void markGenerated(LocalDate date, Instant now) {
        this.lastGeneratedFor = date;
        this.updatedAt = now;
    }

    public void deactivate(Instant now) {
        this.active = false;
        this.updatedAt = now;
    }

    public Map<String, Object> auditValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("categoryId", categoryId);
        values.put("amount", amount.toPlainString());
        values.put("paymentMethod", paymentMethod.name());
        values.put("dayOfMonth", dayOfMonth);
        values.put("comment", comment);
        values.put("active", active);
        return values;
    }

    /** Поля шаблона из запроса, уже проверенные. */
    public record Details(long categoryId, BigDecimal amount, ExpensePaymentMethod paymentMethod, int dayOfMonth,
                         String comment) {
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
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

    public int getDayOfMonth() {
        return dayOfMonth;
    }

    public String getComment() {
        return comment;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDate getLastGeneratedFor() {
        return lastGeneratedFor;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public long getVersion() {
        return version;
    }
}
