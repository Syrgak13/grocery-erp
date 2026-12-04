package kg.groceryerp.stores.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** Настройки магазина 1:1 (DATABASE §3.1). Значения по умолчанию — те же, что в миграции V002. */
@Entity
@Table(name = "store_settings")
public class StoreSettings {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    private boolean blockOnExpiryDay;
    @Column(name = "expiry_t1_days")
    private short expiryT1Days;
    @Column(name = "expiry_t2_days")
    private short expiryT2Days;
    @Column(name = "expiry_t3_days")
    private short expiryT3Days;
    private short riskWindowDays;
    @Column(precision = 5, scale = 2)
    private BigDecimal staffDiscountLimitPct;
    private short returnWindowDays;
    private short defaultLeadTimeDays;
    private short defaultOrderCycleDays;
    private short defaultSafetyDays;
    private short overdueOrderIgnoreDays;

    @Version
    private long version;

    @Column(nullable = false)
    private Instant updatedAt;

    private Long updatedBy;

    protected StoreSettings() {
    }

    public static StoreSettings defaultsFor(long storeId, Instant now) {
        StoreSettings settings = new StoreSettings();
        settings.storeId = storeId;
        settings.apply(new StoreSettingsValues(false, 3, 7, 14, 28, new BigDecimal("10.00"), 14, 2, 7, 2, 14), now, null);
        return settings;
    }

    public StoreSettingsValues values() {
        return new StoreSettingsValues(blockOnExpiryDay, expiryT1Days, expiryT2Days, expiryT3Days, riskWindowDays,
                staffDiscountLimitPct, returnWindowDays, defaultLeadTimeDays, defaultOrderCycleDays,
                defaultSafetyDays, overdueOrderIgnoreDays);
    }

    public void apply(StoreSettingsValues values, Instant now, Long userId) {
        values.validate();
        blockOnExpiryDay = values.blockOnExpiryDay();
        expiryT1Days = (short) values.expiryT1Days();
        expiryT2Days = (short) values.expiryT2Days();
        expiryT3Days = (short) values.expiryT3Days();
        riskWindowDays = (short) values.riskWindowDays();
        staffDiscountLimitPct = values.staffDiscountLimitPct();
        returnWindowDays = (short) values.returnWindowDays();
        defaultLeadTimeDays = (short) values.defaultLeadTimeDays();
        defaultOrderCycleDays = (short) values.defaultOrderCycleDays();
        defaultSafetyDays = (short) values.defaultSafetyDays();
        overdueOrderIgnoreDays = (short) values.overdueOrderIgnoreDays();
        updatedAt = now;
        updatedBy = userId;
    }

    public Long getStoreId() {
        return storeId;
    }

    public long getVersion() {
        return version;
    }
}
