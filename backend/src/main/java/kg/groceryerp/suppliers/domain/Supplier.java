package kg.groceryerp.suppliers.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/** Поставщик (FR-041–FR-043). Архивный хранится ради истории приёмок, но не выбирается в новых (FR-042). */
@Entity
@Table(name = "supplier")
public class Supplier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false)
    private String name;

    private String contactPerson;
    private String phone;
    private String note;
    private Short leadTimeDays;
    private Short orderCycleDays;
    private boolean active;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Supplier() {
    }

    public static Supplier create(long storeId, SupplierDetails details, Instant now) {
        Supplier supplier = new Supplier();
        supplier.storeId = storeId;
        supplier.active = true;
        supplier.createdAt = now;
        supplier.apply(details, now);
        return supplier;
    }

    public void update(SupplierDetails details, Instant now) {
        apply(details, now);
    }

    private void apply(SupplierDetails details, Instant now) {
        details.validate();
        name = details.name();
        contactPerson = details.contactPerson();
        phone = details.phone();
        note = details.note();
        leadTimeDays = details.leadTimeDays() == null ? null : details.leadTimeDays().shortValue();
        orderCycleDays = details.orderCycleDays() == null ? null : details.orderCycleDays().shortValue();
        updatedAt = now;
    }

    public void setActive(boolean active, Instant now) {
        this.active = active;
        this.updatedAt = now;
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

    public String getContactPerson() {
        return contactPerson;
    }

    public String getPhone() {
        return phone;
    }

    public String getNote() {
        return note;
    }

    public Integer getLeadTimeDays() {
        return leadTimeDays == null ? null : leadTimeDays.intValue();
    }

    public Integer getOrderCycleDays() {
        return orderCycleDays == null ? null : orderCycleDays.intValue();
    }

    public boolean isActive() {
        return active;
    }

    public long getVersion() {
        return version;
    }
}
