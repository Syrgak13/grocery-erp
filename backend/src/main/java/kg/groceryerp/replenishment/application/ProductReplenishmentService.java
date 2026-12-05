package kg.groceryerp.replenishment.application;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductCatalog.ReplenishmentParams;
import kg.groceryerp.catalog.api.ProductCatalog.ReplenishmentProduct;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.stores.api.StoreDirectory.ReplenishmentRules;
import kg.groceryerp.suppliers.api.ProductSuppliers;
import kg.groceryerp.suppliers.api.ProductSuppliers.Link;
import kg.groceryerp.suppliers.api.SupplierDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Параметры пополнения товара (FR-028) и связь товар–поставщик (FR-044, BR-131): предпочтительный поставщик,
 * кратность, минимальный заказ, страховой запас и свой срок поставки у каждого поставщика.
 */
@Service
public class ProductReplenishmentService {

    static final BigDecimal MAX_QUANTITY = new BigDecimal("999999");
    static final int MAX_SUPPLIERS = 20;

    public record Settings(ReplenishmentProduct product, List<Link> links, ReplenishmentRules defaults) {
    }

    public record Update(Long preferredSupplierId, Integer safetyDays, String orderMultiple, String minOrderQty,
                         List<SupplierLead> suppliers) {

        public record SupplierLead(Long supplierId, Integer leadTimeDays) {
        }
    }

    private final ProductCatalog catalog;
    private final SupplierDirectory suppliers;
    private final ProductSuppliers productSuppliers;
    private final StoreDirectory stores;

    public ProductReplenishmentService(ProductCatalog catalog, SupplierDirectory suppliers,
                                       ProductSuppliers productSuppliers, StoreDirectory stores) {
        this.catalog = catalog;
        this.suppliers = suppliers;
        this.productSuppliers = productSuppliers;
        this.stores = stores;
    }

    @Transactional(readOnly = true)
    public Settings get(CurrentUser user, long productId) {
        ReplenishmentProduct product = load(user, productId);
        return new Settings(product, productSuppliers.linksOf(user.storeId(), productId),
                stores.replenishmentRules(user.storeId()));
    }

    @Transactional
    public Settings update(CurrentUser user, long productId, Update update) {
        ReplenishmentProduct product = load(user, productId);
        Long preferred = update.preferredSupplierId();
        if (preferred != null && !preferred.equals(product.preferredSupplierId())) {
            requireActiveSupplier(user.storeId(), preferred, "preferredSupplierId");
        }
        Integer safetyDays = update.safetyDays();
        if (safetyDays != null && (safetyDays < 0 || safetyDays > 30)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "safetyDays", Map.of("min", 0, "max", 30));
        }
        BigDecimal multiple = quantity(update.orderMultiple(), product.unit(), "orderMultiple", false);
        BigDecimal minOrder = quantity(update.minOrderQty(), product.unit(), "minOrderQty", true);
        List<Update.SupplierLead> leads = update.suppliers() == null ? List.of() : update.suppliers();
        if (leads.size() > MAX_SUPPLIERS) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "suppliers", Map.of("max", MAX_SUPPLIERS));
        }
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < leads.size(); i++) {
            Update.SupplierLead lead = leads.get(i);
            String field = "suppliers[" + i + "].";
            if (lead == null || lead.supplierId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "supplierId");
            }
            if (!seen.add(lead.supplierId())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "supplierId");
            }
            if (suppliers.find(user.storeId(), lead.supplierId()).isEmpty()) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "supplierId");
            }
            if (lead.leadTimeDays() != null && (lead.leadTimeDays() < 0 || lead.leadTimeDays() > 60)) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "leadTimeDays",
                        Map.of("min", 0, "max", 60));
            }
        }
        catalog.updateReplenishment(user.storeId(), user.userId(), productId,
                new ReplenishmentParams(preferred, safetyDays, multiple, minOrder));
        for (Update.SupplierLead lead : leads) {
            productSuppliers.setLeadTime(user.storeId(), productId, lead.supplierId(), lead.leadTimeDays());
        }
        return get(user, productId);
    }

    private ReplenishmentProduct load(CurrentUser user, long productId) {
        return catalog.replenishmentProduct(user.storeId(), productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void requireActiveSupplier(long storeId, long supplierId, String field) {
        var supplier = suppliers.find(storeId, supplierId)
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, field));
        if (!supplier.active()) {
            throw BusinessException.forField(ErrorCode.SUPPLIER_ARCHIVED, field);
        }
    }

    /** Кратность — больше 0, минимальный заказ — от 0; оба не больше 999 999, у штучных — целые. */
    private static BigDecimal quantity(String text, String unit, String field, boolean zeroAllowed) {
        if (text == null || text.isBlank()) {
            return null;
        }
        BigDecimal value = DecimalInput.quantity(text, unit, field);
        if (value.signum() < 0 || (!zeroAllowed && value.signum() == 0) || value.compareTo(MAX_QUANTITY) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field);
        }
        return value;
    }
}
