package kg.groceryerp.replenishment.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductCatalog.ReplenishmentProduct;
import kg.groceryerp.expiration.api.DemandOutlook;
import kg.groceryerp.expiration.api.DemandOutlook.ProductOutlook;
import kg.groceryerp.purchases.api.PurchaseOrders;
import kg.groceryerp.purchases.api.PurchaseOrders.OpenLine;
import kg.groceryerp.replenishment.api.LowStock;
import kg.groceryerp.replenishment.domain.ReplenishmentCalculator;
import kg.groceryerp.replenishment.domain.ReplenishmentCalculator.Result;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.stores.api.StoreDirectory.ReplenishmentRules;
import kg.groceryerp.suppliers.api.ProductSuppliers;
import kg.groceryerp.suppliers.api.ProductSuppliers.Link;
import kg.groceryerp.suppliers.api.SupplierDirectory;
import kg.groceryerp.suppliers.api.SupplierDirectory.SupplierTerms;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Объяснимое пополнение (FR-191–FR-198, BR-170–BR-178, ALGORITHMS §11). Рекомендации считаются при каждом запросе
 * по текущим остаткам, продажам и заказам; ничего не хранится и фоновых задач нет (AC-REPL-09). Заказ поставщику
 * появляется только по действию OWNER ({@link #createOrder}).
 */
@Service
public class ReplenishmentService implements LowStock {

    static final int MAX_ORDER_LINES = 200;

    /** Откуда взят поставщик (BR-132). */
    public enum SupplierSource {
        PREFERRED, LAST_PURCHASE, NONE
    }

    /** Ожидаемая поставка в объяснении: учтена в E или нет из-за долгой просрочки (BR-151, BR-152). */
    public record ExpectedLine(OpenLine line, int overdueDays, boolean counted) {
    }

    public record Recommendation(ReplenishmentProduct product, SupplierTerms supplier, SupplierSource supplierSource,
                                 Result result, List<ExpectedLine> expected) {
    }

    public record Plan(LocalDate today, List<Recommendation> items) {
    }

    /** Сводка для панели OWNER (FR-172): рекомендации, срочные, поставки на сегодня и просроченные заказы. */
    public record Summary(LocalDate today, int recommendations, int urgent, int expectedToday, int overdueOrders) {
    }

    public record OrderLineInput(Long productId, String quantity) {
    }

    private final ProductCatalog catalog;
    private final DemandOutlook demand;
    private final SupplierDirectory suppliers;
    private final ProductSuppliers productSuppliers;
    private final PurchaseOrders orders;
    private final StoreDirectory stores;
    private final JsonMapper json;

    public ReplenishmentService(ProductCatalog catalog, DemandOutlook demand, SupplierDirectory suppliers,
                                ProductSuppliers productSuppliers, PurchaseOrders orders, StoreDirectory stores,
                                JsonMapper json) {
        this.catalog = catalog;
        this.demand = demand;
        this.suppliers = suppliers;
        this.productSuppliers = productSuppliers;
        this.orders = orders;
        this.stores = stores;
        this.json = json;
    }

    // ------------------------------------------------------------------ расчёт

    /** Расчёт по всем действующим товарам магазина; в ответе — и товары без рекомендации. */
    @Transactional(readOnly = true)
    public Plan calculate(long storeId) {
        return calculate(storeId, catalog.replenishmentProducts(storeId));
    }

    /**
     * Рекомендации к заказу (FR-191, FR-193): только товары с рекомендацией, срочные сверху. Фильтры: поставщик
     * ({@code 0} — «Без поставщика»), только срочные, категория вместе с подкатегориями.
     */
    @Transactional(readOnly = true)
    public Plan recommendations(CurrentUser user, Long supplierId, boolean urgentOnly, Long categoryId) {
        Set<Long> scope = categoryId == null ? null : new HashSet<>(catalog.activeProductIds(user.storeId(), categoryId));
        Plan plan = calculate(user.storeId());
        List<Recommendation> items = plan.items().stream()
                .filter(r -> r.result().recommended())
                .filter(r -> !urgentOnly || r.result().urgent())
                .filter(r -> supplierId == null || supplierId == supplierKey(r))
                .filter(r -> scope == null || scope.contains(r.product().id()))
                .sorted(Comparator.comparing((Recommendation r) -> !r.result().urgent())
                        .thenComparing(r -> r.product().name()))
                .toList();
        return new Plan(plan.today(), items);
    }

    /** Одна рекомендация с полным объяснением (FR-192), в том числе «рекомендации нет» и архивный товар. */
    @Transactional(readOnly = true)
    public Recommendation recommendation(CurrentUser user, long productId) {
        ReplenishmentProduct product = catalog.replenishmentProduct(user.storeId(), productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return calculate(user.storeId(), List.of(product)).items().getFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LowStock.Item> lowStock(long storeId) {
        return calculate(storeId).items().stream()
                .filter(r -> r.result().available().compareTo(r.result().reorderPoint()) <= 0)
                .sorted(Comparator.comparing((Recommendation r) -> !r.result().urgent())
                        .thenComparing(r -> r.product().name()))
                .map(r -> new LowStock.Item(r.product().id(), r.product().name(), r.product().unit(),
                        r.result().stock(), r.result().urgent()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Summary summary(CurrentUser user) {
        Plan plan = calculate(user.storeId());
        int recommended = 0;
        int urgent = 0;
        for (Recommendation r : plan.items()) {
            if (r.result().recommended()) {
                recommended++;
                if (r.result().urgent()) {
                    urgent++;
                }
            }
        }
        Set<Long> today = new HashSet<>();
        Set<Long> overdue = new HashSet<>();
        for (OpenLine line : orders.openLines(user.storeId())) {
            if (line.expectedDate().isEqual(plan.today())) {
                today.add(line.orderId());
            } else if (line.expectedDate().isBefore(plan.today())) {
                overdue.add(line.orderId());
            }
        }
        return new Summary(plan.today(), recommended, urgent, today.size(), overdue.size());
    }

    public static long supplierKey(Recommendation r) {
        return r.supplier() == null ? 0L : r.supplier().id();
    }

    private Plan calculate(long storeId, List<ReplenishmentProduct> products) {
        LocalDate today = demand.today();
        ReplenishmentRules rules = stores.replenishmentRules(storeId);
        Map<Long, ProductOutlook> outlooks = demand.outlook(storeId,
                products.stream().map(ReplenishmentProduct::id).toList());
        Map<Long, SupplierTerms> terms = suppliers.terms(storeId).stream()
                .collect(Collectors.toMap(SupplierTerms::id, Function.identity()));
        Map<Long, List<Link>> links = productSuppliers.links(storeId).stream()
                .collect(Collectors.groupingBy(Link::productId));
        Map<Long, List<OpenLine>> open = orders.openLines(storeId).stream()
                .collect(Collectors.groupingBy(OpenLine::productId));

        List<Recommendation> items = new ArrayList<>(products.size());
        for (ReplenishmentProduct product : products) {
            ProductOutlook outlook = outlooks.get(product.id());
            if (outlook == null) {
                continue;
            }
            List<Link> productLinks = links.getOrDefault(product.id(), List.of());
            SupplierSource source = SupplierSource.NONE;
            SupplierTerms supplier = null;
            SupplierTerms preferred = product.preferredSupplierId() == null ? null
                    : terms.get(product.preferredSupplierId());
            if (preferred != null && preferred.active()) {
                supplier = preferred;
                source = SupplierSource.PREFERRED;
            } else {
                supplier = productLinks.stream()
                        .filter(l -> l.lastPurchaseAt() != null)
                        .sorted(Comparator.comparing(Link::lastPurchaseAt).reversed())
                        .map(l -> terms.get(l.supplierId()))
                        .filter(t -> t != null && t.active())
                        .findFirst().orElse(null);
                if (supplier != null) {
                    source = SupplierSource.LAST_PURCHASE;
                }
            }
            int lead = rules.leadTimeDays();
            int cycle = rules.orderCycleDays();
            if (supplier != null) {
                long supplierId = supplier.id();
                Integer override = productLinks.stream().filter(l -> l.supplierId() == supplierId)
                        .map(Link::leadTimeDays).filter(Objects::nonNull).findFirst().orElse(null);
                lead = override != null ? override
                        : supplier.leadTimeDays() != null ? supplier.leadTimeDays() : rules.leadTimeDays();
                cycle = supplier.orderCycleDays() != null ? supplier.orderCycleDays() : rules.orderCycleDays();
            }
            LocalDate horizon = today.plusDays((long) lead + cycle);
            List<ExpectedLine> expected = new ArrayList<>();
            BigDecimal e = BigDecimal.ZERO;
            for (OpenLine line : open.getOrDefault(product.id(), List.of())) {
                if (line.expectedDate().isAfter(horizon)) {
                    continue;
                }
                int overdue = line.expectedDate().isBefore(today)
                        ? Math.toIntExact(ChronoUnit.DAYS.between(line.expectedDate(), today)) : 0;
                boolean counted = overdue <= rules.overdueOrderIgnoreDays();
                if (counted) {
                    e = e.add(line.expectedQty());
                }
                expected.add(new ExpectedLine(line, overdue, counted));
            }
            var batches = outlook.batches().stream()
                    .map(b -> new ReplenishmentCalculator.BatchRisk(b.sellDays(), b.riskQty())).toList();
            Result result = ReplenishmentCalculator.calculate(new ReplenishmentCalculator.Input(outlook.dailyDemand(),
                    outlook.periodDays(), lead, cycle,
                    product.safetyDays() != null ? product.safetyDays() : rules.safetyDays(), outlook.goodStock(),
                    batches, e, product.orderMultiple(), product.minOrderQty(),
                    product.trackExpiry() ? product.shelfLifeDays() : null, "PCS".equals(product.unit())));
            items.add(new Recommendation(product, supplier, source, result, expected));
        }
        return new Plan(today, items);
    }

    // ------------------------------------------------------------------ заказ из рекомендаций

    /**
     * Черновик заказа из выбранных рекомендаций (FR-194, FR-195, AC-REPL-07, AC-PUR-12). Количество может
     * отличаться от рекомендации; в строке сохраняются рекомендация и объяснение, посчитанные сервером сейчас.
     * Товару без поставщика выбранный поставщик запоминается как предпочтительный (план Sprint 9, вопрос 3).
     *
     * @return id черновика заказа
     */
    @Transactional
    public long createOrder(CurrentUser user, Long supplierId, LocalDate expectedDate, List<OrderLineInput> input) {
        if (supplierId == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "supplierId");
        }
        List<OrderLineInput> lines = input == null ? List.of() : input;
        if (lines.isEmpty() || lines.size() > MAX_ORDER_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_ORDER_LINES));
        }
        Map<Long, ReplenishmentProduct> products = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            OrderLineInput line = lines.get(i);
            if (line == null || line.productId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines[" + i + "].productId");
            }
            ReplenishmentProduct product = catalog.replenishmentProduct(user.storeId(), line.productId())
                    .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND,
                            "lines[" + lines.indexOf(line) + "].productId"));
            products.put(product.id(), product);
        }
        Map<Long, Recommendation> recommendations = calculate(user.storeId(), List.copyOf(products.values())).items()
                .stream().collect(Collectors.toMap(r -> r.product().id(), Function.identity()));
        List<PurchaseOrders.DraftLine> draft = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            OrderLineInput line = lines.get(i);
            ReplenishmentProduct product = products.get(line.productId());
            BigDecimal quantity = DecimalInput.quantity(line.quantity(), product.unit(), "lines[" + i + "].quantity");
            Recommendation rec = recommendations.get(product.id());
            BigDecimal recommended = rec == null || !rec.result().recommended() ? null : rec.result().result();
            String explanation = rec == null ? null : json.writeValueAsString(explanation(rec));
            draft.add(new PurchaseOrders.DraftLine(product.id(), quantity, recommended, explanation));
        }
        long orderId = orders.createDraft(user.storeId(), user.userId(), supplierId, expectedDate, draft);
        for (Recommendation rec : recommendations.values()) {
            if (rec.supplierSource() == SupplierSource.NONE) {
                catalog.setPreferredSupplierIfMissing(user.storeId(), user.userId(), rec.product().id(), supplierId);
            }
        }
        return orderId;
    }

    /**
     * Объяснение структурой (ALGORITHMS §11.3, FR-208): числа строками, текст собирает клиент по шаблону.
     * Ожидаемые поставки — с номером заказа, датой и просрочкой.
     */
    public static Map<String, Object> explanation(Recommendation rec) {
        Result r = rec.result();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("D", r.dailyDemand().toPlainString());
        params.put("periodDays", r.periodDays());
        params.put("L", r.leadTimeDays());
        params.put("R", r.orderCycleDays());
        params.put("safetyDays", r.safetyDays());
        params.put("SS", r.safetyStock().toPlainString());
        params.put("ROP", r.reorderPoint().toPlainString());
        params.put("T", r.target().toPlainString());
        params.put("stock", r.stock().toPlainString());
        params.put("expiringBeforeDelivery", r.expiringBeforeDelivery().toPlainString());
        params.put("A", r.available().toPlainString());
        params.put("E", r.expected().toPlainString());
        List<Map<String, Object>> expected = new ArrayList<>();
        for (ExpectedLine e : rec.expected()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("orderId", e.line().orderId());
            item.put("orderNumber", e.line().orderNumber());
            item.put("expectedDate", e.line().expectedDate().toString());
            item.put("quantity", e.line().expectedQty().setScale(3).toPlainString());
            item.put("overdueDays", e.overdueDays());
            item.put("counted", e.counted());
            expected.add(item);
        }
        params.put("expected", expected);
        params.put("need", r.need().toPlainString());
        params.put("multiple", r.multiple().toPlainString());
        params.put("minOrder", r.minOrder().toPlainString());
        params.put("cap", r.cap() == null ? null : r.cap().toPlainString());
        params.put("result", r.result().toPlainString());
        params.put("recommended", r.recommended());
        params.put("flags", r.flags().stream().map(Enum::name).toList());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", "REPLENISHMENT_EXPLANATION");
        result.put("params", params);
        return result;
    }

    /** Сроки всех поставщиков магазина (для карточки товара). */
    @Transactional(readOnly = true)
    public List<SupplierTerms> supplierTerms(long storeId) {
        return suppliers.terms(storeId);
    }

    /** Имена поставщиков для ответа. */
    @Transactional(readOnly = true)
    public Map<Long, String> supplierNames(long storeId, Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        suppliers.findAll(storeId, ids).forEach((id, ref) -> names.put(id, ref.name()));
        return names;
    }
}
