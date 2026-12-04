package kg.groceryerp.stores.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Магазин — арендатор (DATABASE §3.1). Валюта и часовой пояс фиксированы (FR-012) и не меняются кодом. */
@Entity
@Table(name = "store")
public class Store {

    public static final String CURRENCY = "KGS";
    public static final String TIME_ZONE = "Asia/Bishkek";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    private String address;

    private String phone;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "time_zone", nullable = false, updatable = false)
    private String timeZone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StoreStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Store() {
    }

    public static Store register(String name, String address, Instant now) {
        Store store = new Store();
        store.name = name;
        store.address = blankToNull(address);
        store.currency = CURRENCY;
        store.timeZone = TIME_ZONE;
        store.status = StoreStatus.ACTIVE;
        store.createdAt = now;
        return store;
    }

    public void updateContacts(String name, String address, String phone) {
        this.name = name;
        this.address = blankToNull(address);
        this.phone = blankToNull(phone);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public String getPhone() {
        return phone;
    }

    public String getCurrency() {
        return currency;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public StoreStatus getStatus() {
        return status;
    }
}
