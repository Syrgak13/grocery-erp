package kg.groceryerp.expiration.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.expiration.api.ExpiryOverview;
import kg.groceryerp.expiration.domain.DailyDemand;
import kg.groceryerp.expiration.domain.ExpiryAction;
import kg.groceryerp.expiration.domain.ExpiryGroup;
import kg.groceryerp.expiration.domain.RiskAssessor;
import kg.groceryerp.expiration.domain.RiskAssessor.BatchRisk;
import kg.groceryerp.expiration.domain.RiskLevel;
import kg.groceryerp.expiration.domain.RiskRules;
import kg.groceryerp.expiration.domain.SavedEstimate;
import kg.groceryerp.expiration.persistence.ExpiryRecords;
import kg.groceryerp.expiration.domain.ActionMark;
import kg.groceryerp.expiration.domain.RiskEvent;
import kg.groceryerp.inventory.api.ExpiryStock;
import kg.groceryerp.inventory.api.ExpiryStock.BatchStock;
import kg.groceryerp.inventory.api.ExpiryStock.ProductCost;
import kg.groceryerp.returns.api.ReturnFigures;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.time.ReportPeriod;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.users.api.UserAccounts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Сроки годности, риск и центр действий (FR-141–FR-146, FR-181–FR-187, ALGORITHMS §10). Риск не хранится: он
 * считается по текущим остаткам при каждом запросе (план Sprint 8, вопрос 2). Ночная задача в 00:05 и кнопка
 * «Пересчитать» только записывают переходы партий в CRITICAL/HIGH для оценки «сохранено» (BR-167).
 */
@Service
public class ExpiryService implements ExpiryOverview {

    private static final Logger log = LoggerFactory.getLogger(ExpiryService.class);
    static final Duration RECALCULATE_INTERVAL = Duration.ofMinutes(1);
    static final int MAX_COMMENT = 500;
    private static final Set<RiskLevel> EVENT_LEVELS = Set.of(RiskLevel.CRITICAL, RiskLevel.HIGH);
    private static final Set<RiskLevel> ACTION_LEVELS = Set.of(RiskLevel.EXPIRED, RiskLevel.CRITICAL, RiskLevel.HIGH,
            RiskLevel.MEDIUM);

    /**
     * Оценка одной партии. {@code price} — цена продажи партии (уценка или розничная); {@code valueAtCost} и
     * {@code valueAtRetail} — стоимость под риском (BR-164), их видит только OWNER.
     */
    public record Item(BatchStock batch, ProductSnapshot product, BigDecimal avgCost, BigDecimal price,
                       DailyDemand demand, BatchRisk risk, BigDecimal valueAtCost, BigDecimal valueAtRetail,
                       List<ExpiryAction> recommended) {
    }

    public record Assessment(LocalDate today, RiskRules rules, List<Item> items) {
    }

    /** Сумма под риском по уровню (для панели, FR-172). */
    public record LevelTotal(RiskLevel level, int batchCount, BigDecimal valueAtCost, BigDecimal valueAtRetail) {
    }

    public record Summary(LocalDate today, List<LevelTotal> levels, BigDecimal atRiskValueAtCost, int expiredBatchCount,
                          int todayBatchCount) {
    }

    /** Партия центра действий: доступные этому пользователю рекомендации и уже выполненные действия. */
    public record ActionItem(Item item, List<ExpiryAction> available, List<ActionMark> done) {
    }

    public record MarkInput(Long batchId, ExpiryAction action, String linkedDocType, Long linkedDocId, String comment) {
    }

    public record Marked(ActionMark mark, boolean created) {
    }

    public record SavedRow(long batchId, long batchNumber, long productId, String productName, String unit,
                           RiskLevel level, LocalDate eventDate, BigDecimal riskQtyAtEvent, BigDecimal soldAfter,
                           BigDecimal counted, BigDecimal saved) {
    }

    public record SavedReport(ReportPeriod period, List<SavedRow> rows, BigDecimal total) {
    }

    public record Recalculated(Instant at, int newEvents) {
    }

    private final ExpiryStock stock;
    private final ProductCatalog catalog;
    private final SalesFigures sales;
    private final ReturnFigures returns;
    private final StoreDirectory stores;
    private final UserAccounts users;
    private final ExpiryRecords records;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final TransactionTemplate tx;
    private final Map<Long, Instant> lastRecalculation = new ConcurrentHashMap<>();

    public ExpiryService(ExpiryStock stock, ProductCatalog catalog, SalesFigures sales, ReturnFigures returns,
                         StoreDirectory stores, UserAccounts users, ExpiryRecords records, AuditLog audit,
                         BusinessClock clock, TransactionTemplate tx) {
        this.stock = stock;
        this.catalog = catalog;
        this.sales = sales;
        this.returns = returns;
        this.stores = stores;
        this.users = users;
        this.records = records;
        this.audit = audit;
        this.clock = clock;
        this.tx = tx;
    }

    // ------------------------------------------------------------------ оценка

    /** Все партии магазина со сроком и остатком, от самых срочных. Товары без учёта сроков пропускаются (BR-022). */
    @Transactional(readOnly = true)
    public Assessment assess(long storeId) {
        LocalDate today = clock.today();
        var settings = stores.expiryRules(storeId);
        RiskRules rules = new RiskRules(settings.t1Days(), settings.t2Days(), settings.t3Days(),
                settings.riskWindowDays(), settings.blockOnExpiryDay());
        Map<Long, List<BatchStock>> byProduct = new LinkedHashMap<>();
        for (BatchStock batch : stock.batchesWithExpiry(storeId)) {
            byProduct.computeIfAbsent(batch.productId(), id -> new ArrayList<>()).add(batch);
        }
        if (byProduct.isEmpty()) {
            return new Assessment(today, rules, List.of());
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId, byProduct.keySet());
        Map<Long, ProductCost> costs = stock.productCosts(storeId, byProduct.keySet());
        LocalDate windowFrom = today.minusDays(rules.windowDays());
        LocalDate windowTo = today.minusDays(1);
        Map<String, BigDecimal> sold = sales.grouped(storeId, windowFrom, windowTo,
                SalesFigures.Grouping.PRODUCT, Map.of()).stream()
                .collect(Collectors.toMap(SalesFigures.Row::key, SalesFigures.Row::quantity));
        Map<String, BigDecimal> returned = returns.grouped(storeId, windowFrom, windowTo,
                SalesFigures.Grouping.PRODUCT, Map.of()).stream()
                .collect(Collectors.toMap(ReturnFigures.Row::key, ReturnFigures.Row::quantity));

        List<Item> items = new ArrayList<>();
        byProduct.forEach((productId, batches) -> {
            ProductSnapshot product = products.get(productId);
            if (product == null || !product.trackExpiry()) {
                return;
            }
            ProductCost cost = costs.get(productId);
            BigDecimal avg = cost == null ? BigDecimal.ZERO : cost.avgCost();
            String key = String.valueOf(productId);
            DailyDemand demand = DailyDemand.of(sold.getOrDefault(key, BigDecimal.ZERO),
                    returned.getOrDefault(key, BigDecimal.ZERO), cost == null ? null : cost.firstReceiptDate(), today,
                    rules.windowDays());
            List<RiskAssessor.BatchInput> inputs = batches.stream()
                    .map(b -> new RiskAssessor.BatchInput(b.batchId(), b.expiryDate(), b.qtyOnHand(), b.blocked()))
                    .toList();
            List<BatchRisk> risks = RiskAssessor.assess(inputs, demand.perDay(), "PCS".equals(product.unit()), today,
                    rules);
            for (int i = 0; i < batches.size(); i++) {
                BatchStock batch = batches.get(i);
                BatchRisk risk = risks.get(i);
                BigDecimal price = batch.markdownPrice() != null ? batch.markdownPrice() : product.retailPrice();
                items.add(new Item(batch, product, avg, price, demand, risk, money(risk.riskQty().multiply(avg)),
                        money(risk.riskQty().multiply(price)), ExpiryAction.recommendedFor(risk.level())));
            }
        });
        items.sort(Comparator.comparing((Item i) -> i.risk().level())
                .thenComparing(i -> i.batch().expiryDate())
                .thenComparing(i -> i.product().name())
                .thenComparingLong(i -> i.batch().batchId()));
        return new Assessment(today, rules, items);
    }

    public LocalDate today() {
        return clock.today();
    }

    @Transactional(readOnly = true)
    public Assessment assess(CurrentUser user) {
        return assess(user.storeId());
    }

    @Override
    @Transactional(readOnly = true)
    public ExpiryOverview.Counts counts(long storeId) {
        Map<ExpiryGroup, List<Item>> groups = groups(assess(storeId));
        return new ExpiryOverview.Counts(size(groups, ExpiryGroup.EXPIRED), size(groups, ExpiryGroup.TODAY),
                size(groups, ExpiryGroup.CRITICAL), size(groups, ExpiryGroup.HIGH), size(groups, ExpiryGroup.MEDIUM));
    }

    private static int size(Map<ExpiryGroup, List<Item>> groups, ExpiryGroup group) {
        return groups.getOrDefault(group, List.of()).size();
    }

    /** Списки сроков по группам (FR-141); группы без партий отсутствуют. */
    public static Map<ExpiryGroup, List<Item>> groups(Assessment assessment) {
        Map<ExpiryGroup, List<Item>> groups = new EnumMap<>(ExpiryGroup.class);
        for (Item item : assessment.items()) {
            if (item.risk().group() != null) {
                groups.computeIfAbsent(item.risk().group(), g -> new ArrayList<>()).add(item);
            }
        }
        groups.values().forEach(list -> list.sort(Comparator.comparing((Item i) -> i.batch().expiryDate())
                .thenComparing(i -> i.product().name()).thenComparingLong(i -> i.batch().batchId())));
        return groups;
    }

    /** Оценка риска с фильтрами уровня и категории (категория — вместе с товарами без подкатегорий, как в отчётах). */
    @Transactional(readOnly = true)
    public Assessment risk(CurrentUser user, RiskLevel level, Long categoryId) {
        Assessment assessment = assess(user);
        Map<Long, ProductCatalog.ProductCategory> categories = categoryId == null ? Map.of()
                : catalog.productCategories(user.storeId());
        List<Item> items = assessment.items().stream()
                .filter(i -> level == null || i.risk().level() == level)
                .filter(i -> categoryId == null || categoryOf(categories, i.product().id()) == categoryId)
                .toList();
        return new Assessment(assessment.today(), assessment.rules(), items);
    }

    @Transactional(readOnly = true)
    public Summary summary(CurrentUser user) {
        Assessment assessment = assess(user);
        List<LevelTotal> levels = new ArrayList<>();
        BigDecimal atRisk = BigDecimal.ZERO;
        for (RiskLevel level : RiskLevel.values()) {
            List<Item> items = assessment.items().stream()
                    .filter(i -> i.risk().level() == level && i.risk().atRisk()).toList();
            BigDecimal atCost = items.stream().map(Item::valueAtCost).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal atRetail = items.stream().map(Item::valueAtRetail).reduce(BigDecimal.ZERO, BigDecimal::add);
            levels.add(new LevelTotal(level, items.size(), atCost, atRetail));
            if (level != RiskLevel.LOW) {
                atRisk = atRisk.add(atCost);
            }
        }
        int expired = (int) assessment.items().stream().filter(i -> i.risk().level() == RiskLevel.EXPIRED).count();
        int today = (int) assessment.items().stream().filter(i -> i.risk().group() == ExpiryGroup.TODAY).count();
        return new Summary(assessment.today(), levels, atRisk, expired, today);
    }

    // ------------------------------------------------------------------ центр действий

    /**
     * Партии уровней EXPIRED–MEDIUM с рекомендациями (FR-142). STAFF видит только «выложить вперёд» (FR-146);
     * списание — если у него есть право списания.
     */
    @Transactional(readOnly = true)
    public List<ActionItem> actions(CurrentUser user) {
        List<Item> items = assess(user).items().stream()
                .filter(i -> ACTION_LEVELS.contains(i.risk().level())).toList();
        Map<Long, List<ActionMark>> done = records.actions(user.storeId(),
                        items.stream().map(i -> i.batch().batchId()).toList()).stream()
                .collect(Collectors.groupingBy(ActionMark::batchId));
        List<ActionItem> result = new ArrayList<>();
        for (Item item : items) {
            List<ExpiryAction> available = item.recommended().stream().filter(a -> allowed(user, a)).toList();
            if (!available.isEmpty()) {
                result.add(new ActionItem(item, available, done.getOrDefault(item.batch().batchId(), List.of())));
            }
        }
        return result;
    }

    /**
     * Отметка выполнения (FR-143). «Списать» требует ссылки на проведённое списание этой партии; «уценить» —
     * чтобы у партии уже была уценка. Повторная отметка того же действия возвращает существующую.
     */
    @Transactional
    public Marked mark(CurrentUser user, MarkInput input) {
        if (input == null || input.batchId() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "batchId");
        }
        if (input.action() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "action");
        }
        if (!allowed(user, input.action())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        String comment = input.comment() == null || input.comment().isBlank() ? null : input.comment().strip();
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "comment", Map.of("max", MAX_COMMENT));
        }
        BatchStock batch = stock.batch(user.storeId(), input.batchId())
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "batchId"));
        String docType = null;
        Long docId = null;
        if (input.action() == ExpiryAction.WRITE_OFF || input.action() == ExpiryAction.RETURN_TO_SUPPLIER) {
            // Возврат поставщику — списание с причиной RETURN_TO_SUPPLIER (BR-100, план Sprint 9, вопрос 1)
            String reason = input.action() == ExpiryAction.RETURN_TO_SUPPLIER ? "RETURN_TO_SUPPLIER" : null;
            if (input.linkedDocId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "linkedDocId");
            }
            if (input.linkedDocType() != null && !"WRITE_OFF".equals(input.linkedDocType())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "linkedDocType");
            }
            if (!stock.writeOffHasBatch(user.storeId(), input.linkedDocId(), batch.batchId(), reason)) {
                throw BusinessException.forField(ErrorCode.EXPIRY_ACTION_LINK_INVALID, "linkedDocId");
            }
            docType = "WRITE_OFF";
            docId = input.linkedDocId();
        } else if (input.linkedDocType() != null || input.linkedDocId() != null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "linkedDocId");
        }
        if (input.action() == ExpiryAction.MARKDOWN && batch.markdownPrice() == null) {
            throw BusinessException.forField(ErrorCode.EXPIRY_MARKDOWN_MISSING, "batchId");
        }
        var existing = records.action(user.storeId(), batch.batchId(), input.action());
        if (existing.isPresent()) {
            return new Marked(existing.get(), false);
        }
        RiskLevel level = currentLevel(user.storeId(), batch);
        ActionMark mark = new ActionMark(0, batch.batchId(), input.action(), level, docType, docId, comment,
                user.userId(), clock.now());
        records.addAction(user.storeId(), mark);
        ActionMark saved = records.action(user.storeId(), batch.batchId(), input.action()).orElseThrow();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("batchId", batch.batchId());
        details.put("action", input.action().name());
        details.put("level", level.name());
        if (docId != null) {
            details.put("writeOffId", docId);
        }
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.EXPIRY_ACTION_DONE)
                .entity("expiry_action", saved.id()).change(Map.of(), details));
        return new Marked(saved, true);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> userNames(CurrentUser user, List<ActionMark> marks) {
        Set<Long> ids = marks.stream().map(ActionMark::doneBy).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : users.fullNames(user.storeId(), ids);
    }

    // ------------------------------------------------------------------ «сохранено» и пересчёт

    /**
     * «Сохранено от просрочки» за период (FR-186, BR-167): партии, получившие CRITICAL или HIGH в периоде; по каждой
     * берётся первое событие, продажи — со дня события до конца периода.
     */
    @Transactional(readOnly = true)
    public SavedReport saved(CurrentUser user, LocalDate from, LocalDate to) {
        ReportPeriod period = ReportPeriod.resolve(from, to, clock.today());
        Map<Long, RiskEvent> first = new LinkedHashMap<>();
        for (RiskEvent event : records.events(user.storeId(), period.from(), period.to())) {
            first.putIfAbsent(event.batchId(), event);
        }
        if (first.isEmpty()) {
            return new SavedReport(period, List.of(), BigDecimal.ZERO.setScale(2));
        }
        LocalDate earliest = first.values().stream().map(RiskEvent::eventDate).min(LocalDate::compareTo).orElseThrow();
        Map<Long, List<SalesFigures.BatchSale>> salesByBatch = sales.batchSales(user.storeId(), first.keySet(),
                earliest, period.to()).stream().collect(Collectors.groupingBy(SalesFigures.BatchSale::batchId));
        Map<Long, BatchStock> batches = new HashMap<>();
        for (Long batchId : first.keySet()) {
            stock.batch(user.storeId(), batchId).ifPresent(b -> batches.put(batchId, b));
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(),
                batches.values().stream().map(BatchStock::productId).collect(Collectors.toSet()));
        List<SavedRow> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (RiskEvent event : first.values()) {
            BatchStock batch = batches.get(event.batchId());
            ProductSnapshot product = batch == null ? null : products.get(batch.productId());
            if (product == null) {
                continue;
            }
            List<SavedEstimate.DaySale> after = salesByBatch.getOrDefault(event.batchId(), List.of()).stream()
                    .filter(s -> !s.day().isBefore(event.eventDate()))
                    .map(s -> new SavedEstimate.DaySale(s.quantity(), s.cost())).toList();
            var estimate = SavedEstimate.of(event.riskQty(), after);
            rows.add(new SavedRow(batch.batchId(), batch.batchNumber(), product.id(), product.name(), product.unit(),
                    event.level(), event.eventDate(), event.riskQty(), estimate.soldAfter(), estimate.counted(),
                    estimate.amount()));
            total = total.add(estimate.amount());
        }
        rows.sort(Comparator.comparing(SavedRow::saved).reversed().thenComparingLong(SavedRow::batchId));
        return new SavedReport(period, rows, total.setScale(2, RoundingMode.HALF_UP));
    }

    /** Пересчёт по кнопке (FR-144): не чаще раза в минуту на магазин, иначе 429 с {@code retryAfterSeconds}. */
    @Transactional
    public Recalculated recalculate(CurrentUser user) {
        Instant now = clock.now();
        Instant last = lastRecalculation.get(user.storeId());
        if (last != null && last.plus(RECALCULATE_INTERVAL).isAfter(now)) {
            long seconds = Math.max(1, Duration.between(now, last.plus(RECALCULATE_INTERVAL)).toSeconds() + 1);
            throw new BusinessException(ErrorCode.RATE_LIMITED, Map.of("retryAfterSeconds", seconds));
        }
        lastRecalculation.put(user.storeId(), now);
        return new Recalculated(now, recordEvents(user.storeId()));
    }

    /** Каждую ночь в 00:05 по Бишкеку (FR-144, FR-187), по каждому магазину отдельной транзакцией. */
    @Scheduled(cron = "${app.expiry.cron:0 5 0 * * *}", zone = "Asia/Bishkek")
    public void nightly() {
        for (Long storeId : stores.activeStoreIds()) {
            try {
                Integer created = tx.execute(status -> recordEvents(storeId));
                log.info("Expiry recalculation for store {}: {} new risk event(s)", storeId, created);
            } catch (RuntimeException e) {
                log.error("Expiry recalculation failed for store {}", storeId, e);
            }
        }
    }

    /** Записывает переходы в CRITICAL и HIGH с количеством под риском и средней себестоимостью на сегодня. */
    int recordEvents(long storeId) {
        Assessment assessment = assess(storeId);
        Instant now = clock.now();
        int created = 0;
        for (Item item : assessment.items()) {
            if (EVENT_LEVELS.contains(item.risk().level()) && item.risk().atRisk()) {
                RiskEvent event = new RiskEvent(item.batch().batchId(), item.risk().level(), item.risk().riskQty(),
                        item.avgCost().setScale(4, RoundingMode.HALF_UP), assessment.today());
                if (records.addEvent(storeId, event, now)) {
                    created++;
                }
            }
        }
        return created;
    }

    // ------------------------------------------------------------------ вспомогательное

    /** «Выложить вперёд» — любой сотрудник; «списать» — с правом списания; уценка и возврат поставщику — OWNER. */
    static boolean allowed(CurrentUser user, ExpiryAction action) {
        return switch (action) {
            case MOVE_FRONT -> true;
            case WRITE_OFF -> user.has(Permission.STOCK_WRITEOFF);
            case MARKDOWN, RETURN_TO_SUPPLIER -> user.isOwner();
        };
    }

    /** Уровень партии сейчас; партия без остатка (уже списана) — по одним дням до срока, как если бы она вся была под риском. */
    private RiskLevel currentLevel(long storeId, BatchStock batch) {
        for (Item item : assess(storeId).items()) {
            if (item.batch().batchId() == batch.batchId()) {
                return item.risk().level();
            }
        }
        var settings = stores.expiryRules(storeId);
        RiskRules rules = new RiskRules(settings.t1Days(), settings.t2Days(), settings.t3Days(),
                settings.riskWindowDays(), settings.blockOnExpiryDay());
        if (batch.expiryDate() == null) {
            return RiskLevel.LOW;
        }
        int daysLeft = Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(clock.today(), batch.expiryDate()));
        return rules.level(rules.sellDays(daysLeft), true);
    }

    private static long categoryOf(Map<Long, ProductCatalog.ProductCategory> categories, long productId) {
        var category = categories.get(productId);
        return category == null || category.categoryId() == null ? 0 : category.categoryId();
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
