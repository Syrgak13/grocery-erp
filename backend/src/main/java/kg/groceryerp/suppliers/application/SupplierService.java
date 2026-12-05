package kg.groceryerp.suppliers.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.suppliers.api.SupplierDirectory;
import kg.groceryerp.suppliers.domain.Supplier;
import kg.groceryerp.suppliers.domain.SupplierDetails;
import kg.groceryerp.suppliers.persistence.SupplierRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Поставщики (FR-041–FR-043, FR-047). */
@Service
public class SupplierService implements SupplierDirectory {

    /** Результат сохранения: повтор названия — предупреждение, а не ошибка (AC-SUP-01). */
    public record Saved(Supplier supplier, boolean duplicateName) {
    }

    private final SupplierRepository suppliers;
    private final AuditLog audit;
    private final BusinessClock clock;

    public SupplierService(SupplierRepository suppliers, AuditLog audit, BusinessClock clock) {
        this.suppliers = suppliers;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Supplier> list(CurrentUser user, boolean includeArchived) {
        return suppliers.list(user.storeId(), includeArchived && user.isOwner());
    }

    @Transactional(readOnly = true)
    public Supplier get(CurrentUser user, long id) {
        return load(user.storeId(), id);
    }

    @Transactional
    public Saved create(CurrentUser user, SupplierDetails details) {
        details.validate();
        boolean duplicate = suppliers.activeNameTaken(user.storeId(), details.name(), 0);
        Supplier supplier = suppliers.saveAndFlush(Supplier.create(user.storeId(), details, clock.now()));
        record(user, supplier, "CREATED");
        return new Saved(supplier, duplicate);
    }

    @Transactional
    public Saved update(CurrentUser user, long id, SupplierDetails details, long version) {
        Supplier supplier = load(user.storeId(), id);
        if (supplier.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        details.validate();
        boolean duplicate = suppliers.activeNameTaken(user.storeId(), details.name(), id);
        supplier.update(details, clock.now());
        suppliers.saveAndFlush(supplier);
        record(user, supplier, "UPDATED");
        return new Saved(supplier, duplicate);
    }

    @Transactional
    public Supplier setActive(CurrentUser user, long id, boolean active) {
        Supplier supplier = load(user.storeId(), id);
        if (supplier.isActive() != active) {
            supplier.setActive(active, clock.now());
            suppliers.saveAndFlush(supplier);
            record(user, supplier, active ? "RESTORED" : "ARCHIVED");
        }
        return supplier;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupplierRef> find(long storeId, long supplierId) {
        return suppliers.findInStore(storeId, supplierId).map(SupplierService::ref);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, SupplierRef> findAll(long storeId, Collection<Long> supplierIds) {
        if (supplierIds.isEmpty()) {
            return Map.of();
        }
        return suppliers.findAllInStore(storeId, supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getId, SupplierService::ref));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierTerms> terms(long storeId) {
        return suppliers.list(storeId, true).stream()
                .map(s -> new SupplierTerms(s.getId(), s.getName(), s.isActive(), s.getLeadTimeDays(),
                        s.getOrderCycleDays()))
                .toList();
    }

    private static SupplierRef ref(Supplier supplier) {
        return new SupplierRef(supplier.getId(), supplier.getName(), supplier.isActive());
    }

    private Supplier load(long storeId, long id) {
        return suppliers.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void record(CurrentUser user, Supplier supplier, String action) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.SUPPLIER_CHANGED)
                .entity("supplier", supplier.getId())
                .change(null, Map.of("action", action, "name", supplier.getName(), "active", supplier.isActive())));
    }
}
