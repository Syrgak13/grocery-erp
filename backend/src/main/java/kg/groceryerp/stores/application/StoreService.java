package kg.groceryerp.stores.application;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.stores.api.StoreRegistered;
import kg.groceryerp.stores.domain.Store;
import kg.groceryerp.stores.domain.StoreSettings;
import kg.groceryerp.stores.domain.StoreSettingsValues;
import kg.groceryerp.stores.persistence.StoreRepository;
import kg.groceryerp.stores.persistence.StoreSettingsRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сценарии магазина: регистрация, чтение и изменение настроек (FR-009, FR-011, FR-012). */
@Service
public class StoreService implements StoreDirectory {

    private final StoreRepository stores;
    private final StoreSettingsRepository settings;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final ApplicationEventPublisher events;

    public StoreService(StoreRepository stores, StoreSettingsRepository settings, AuditLog audit, BusinessClock clock,
                        ApplicationEventPublisher events) {
        this.stores = stores;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    @Override
    @Transactional
    public long createStore(String name, String address) {
        Store store = stores.save(Store.register(name.strip(), address, clock.now()));
        settings.save(StoreSettings.defaultsFor(store.getId(), clock.now()));
        events.publishEvent(new StoreRegistered(store.getId()));
        return store.getId();
    }

    @Override
    @Transactional
    public void lockStore(long storeId) {
        stores.lockByStoreId(storeId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    @Override
    @Transactional(readOnly = true)
    public String storeName(long storeId) {
        return load(storeId).getName();
    }

    @Transactional(readOnly = true)
    public StoreSnapshot get(CurrentUser user) {
        return new StoreSnapshot(load(user.storeId()), loadSettings(user.storeId()));
    }

    /**
     * Изменение настроек OWNER (FR-011) с оптимистической блокировкой (API.md §1.4): клиент передаёт
     * версию, которую видел; если запись уже изменили, ответ 409 {@code VERSION_CONFLICT}.
     */
    @Transactional
    public StoreSnapshot update(CurrentUser user, StoreUpdate update) {
        Store store = load(user.storeId());
        StoreSettings current = loadSettings(user.storeId());
        if (current.getVersion() != update.version()) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        StoreSettingsValues before = current.values();
        Map<String, Object> contactsBefore = contacts(store);

        store.updateContacts(update.name().strip(), update.address(), update.phone());
        current.apply(update.settings(), clock.now(), user.userId());

        Map<String, Object> oldValue = new LinkedHashMap<>(StoreSettingsValues.difference(before, update.settings(), false));
        Map<String, Object> newValue = new LinkedHashMap<>(StoreSettingsValues.difference(before, update.settings(), true));
        Map<String, Object> contactsAfter = contacts(store);
        contactsAfter.forEach((key, value) -> {
            if (!Objects.equals(value, contactsBefore.get(key))) {
                oldValue.put(key, contactsBefore.get(key));
                newValue.put(key, value);
            }
        });
        if (!newValue.isEmpty()) {
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.STORE_SETTINGS_CHANGED)
                    .entity("store", user.storeId())
                    .change(oldValue, newValue));
        }
        stores.save(store);
        // flush, чтобы @Version увеличилась до ответа и клиент получил новую версию
        StoreSettings saved = settings.saveAndFlush(current);
        return new StoreSnapshot(store, saved);
    }

    private Store load(long storeId) {
        return stores.findByStoreId(storeId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private StoreSettings loadSettings(long storeId) {
        return settings.findByStoreId(storeId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private static Map<String, Object> contacts(Store store) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", store.getName());
        map.put("address", store.getAddress());
        map.put("phone", store.getPhone());
        return map;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<Long> activeStoreIds() {
        return stores.activeIds();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public SaleRules saleRules(long storeId) {
        StoreSettingsValues values = loadSettings(storeId).values();
        return new SaleRules(values.blockOnExpiryDay(), values.staffDiscountLimitPct());
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ReturnRules returnRules(long storeId) {
        StoreSettingsValues values = loadSettings(storeId).values();
        return new ReturnRules(values.returnWindowDays(), values.blockOnExpiryDay());
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ExpiryRules expiryRules(long storeId) {
        StoreSettingsValues values = loadSettings(storeId).values();
        return new ExpiryRules(values.expiryT1Days(), values.expiryT2Days(), values.expiryT3Days(),
                values.riskWindowDays(), values.blockOnExpiryDay());
    }

    @Override
    @Transactional(readOnly = true)
    public ReplenishmentRules replenishmentRules(long storeId) {
        StoreSettingsValues values = loadSettings(storeId).values();
        return new ReplenishmentRules(values.defaultLeadTimeDays(), values.defaultOrderCycleDays(),
                values.defaultSafetyDays(), values.riskWindowDays(), values.overdueOrderIgnoreDays());
    }
}
