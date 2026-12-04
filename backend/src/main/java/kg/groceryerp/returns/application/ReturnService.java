package kg.groceryerp.returns.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.api.StockReturning;
import kg.groceryerp.returns.domain.CustomerReturn;
import kg.groceryerp.returns.domain.ReturnCondition;
import kg.groceryerp.returns.domain.ReturnItem;
import kg.groceryerp.returns.domain.ReturnMath;
import kg.groceryerp.returns.domain.ReturnPlanner;
import kg.groceryerp.returns.persistence.CustomerReturnRepository;
import kg.groceryerp.returns.persistence.ReturnIds;
import kg.groceryerp.returns.persistence.ReturnQueries;
import kg.groceryerp.returns.persistence.ReturnQueries.PriorShares;
import kg.groceryerp.sales.api.SaleReturns;
import kg.groceryerp.sales.api.SaleReturns.SoldLine;
import kg.groceryerp.sales.api.SaleReturns.SoldPart;
import kg.groceryerp.sales.api.SaleReturns.SoldSale;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.users.api.UserAccounts;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Возвраты покупателей (FR-111–FR-117, ALGORITHMS §5.3). Проведение: права и окно → ключ идемпотентности →
 * {@code SELECT sale … FOR UPDATE} → проверки количеств под блокировкой → партии в обратном FEFO (D-035) →
 * приход и списание брака (модуль inventory) → номер → документ → счётчики возвращённого в продаже → аудит.
 */
@Service
public class ReturnService {

    public static final String DOC_TYPE = "RETURN";
    static final int MAX_LINES = 100;
    static final int MAX_COMMENT = 500;

    public record LineInput(Long saleItemId, String quantity, ReturnCondition condition) {
    }

    public record Input(Long saleId, String reasonComment, List<LineInput> lines) {
    }

    public record Outcome(CustomerReturn doc, boolean replayed) {
    }

    /**
     * Строка «что можно вернуть»: {@code returnable} — продано минус возвращено; {@code saleableLimit} — сколько из
     * этого можно принять годным (остальное в истёкших партиях и будет браком, FR-117).
     */
    public record ReturnableLine(SoldLine line, BigDecimal returnable, BigDecimal saleableLimit) {
    }

    /** Экран возврата (P15): чек, окно, строки и прежние возвраты. {@code windowExpired} — только для OWNER. */
    public record Returnable(SoldSale sale, int windowDays, LocalDate lastReturnDay, boolean windowExpired,
                             List<ReturnableLine> lines, List<CustomerReturn> previous) {
    }

    private record Parsed(long saleId, String comment, List<Long> itemIds, List<BigDecimal> quantities,
                          List<ReturnCondition> conditions) {
    }

    private final CustomerReturnRepository returns;
    private final ReturnIds ids;
    private final ReturnQueries queries;
    private final SaleReturns sales;
    private final StockReturning stock;
    private final StoreDirectory stores;
    private final UserAccounts users;
    private final IdempotencyService idempotency;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;

    public ReturnService(CustomerReturnRepository returns, ReturnIds ids, ReturnQueries queries, SaleReturns sales,
                         StockReturning stock, StoreDirectory stores, UserAccounts users, IdempotencyService idempotency,
                         DocumentSequence sequence, AuditLog audit, BusinessClock clock) {
        this.returns = returns;
        this.ids = ids;
        this.queries = queries;
        this.sales = sales;
        this.stock = stock;
        this.stores = stores;
        this.users = users;
        this.idempotency = idempotency;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    /** GET /sales/{id}/returnable. STAFF и чек не сегодняшнего дня — 403 RETURN_REQUIRES_OWNER (BR-095). */
    @Transactional(readOnly = true)
    public Returnable returnable(CurrentUser user, long saleId) {
        SoldSale sale = sales.find(user.storeId(), saleId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        LocalDate today = clock.today();
        StoreDirectory.ReturnRules rules = stores.returnRules(user.storeId());
        requireStaffToday(user, sale, today);
        Map<Long, StockReturning.BatchInfo> batches = stock.batches(user.storeId(), batchIds(sale.lines()));
        List<ReturnableLine> lines = new ArrayList<>();
        for (SoldLine line : sale.lines()) {
            lines.add(new ReturnableLine(line, line.returnable(),
                    ReturnPlanner.saleableLimit(sources(line, batches, today, rules.blockOnExpiryDay()))));
        }
        return new Returnable(sale, rules.windowDays(), ReturnMath.lastReturnDay(sale.businessDate(), rules.windowDays()),
                ReturnMath.windowExpired(sale.businessDate(), rules.windowDays(), today), lines,
                returns.findBySale(user.storeId(), saleId));
    }

    /** FR-111: поиск чека по номеру. */
    @Transactional(readOnly = true)
    public Returnable returnableByNumber(CurrentUser user, Long number) {
        if (number == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "number");
        }
        long saleId = sales.findIdByNumber(user.storeId(), number)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return returnable(user, saleId);
    }

    @Transactional
    public Outcome post(CurrentUser user, UUID key, Input input) {
        Parsed parsed = parse(input);
        SoldSale sale = sales.find(user.storeId(), parsed.saleId())
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "saleId"));
        LocalDate today = clock.today();
        StoreDirectory.ReturnRules rules = stores.returnRules(user.storeId());
        requireStaffToday(user, sale, today);
        if (ReturnMath.windowExpired(sale.businessDate(), rules.windowDays(), today)) {
            throw new BusinessException(ErrorCode.RETURN_WINDOW_EXPIRED, Map.of("windowDays", rules.windowDays(),
                    "lastDay", ReturnMath.lastReturnDay(sale.businessDate(), rules.windowDays()).toString()));
        }
        Map<Long, SoldLine> byId = new HashMap<>();
        sale.lines().forEach(l -> byId.put(l.id(), l));
        List<BigDecimal> quantities = new ArrayList<>();
        StringBuilder canonical = new StringBuilder("return|").append(parsed.saleId()).append('|')
                .append(parsed.comment() == null ? "" : parsed.comment());
        for (int i = 0; i < parsed.itemIds().size(); i++) {
            String field = "lines[" + i + "].";
            SoldLine line = byId.get(parsed.itemIds().get(i));
            if (line == null) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "saleItemId");
            }
            BigDecimal quantity = DecimalInput.quantity(parsed.quantities().get(i) == null ? null
                    : parsed.quantities().get(i).toPlainString(), line.unit(), field + "quantity");
            quantities.add(quantity);
            canonical.append('|').append(line.id()).append(';').append(quantity.toPlainString()).append(';')
                    .append(parsed.conditions().get(i));
        }

        long returnId = ids.nextReturnId();
        var replay = idempotency.register(user.storeId(), key, "RETURN", IdempotencyService.hash(canonical.toString()),
                DOC_TYPE, returnId, user.userId());
        if (replay.isPresent()) {
            return new Outcome(load(user.storeId(), replay.get().documentId()), true);
        }
        // Под блокировкой чека: параллельный возврат того же чека ждёт здесь и потом видит новые счётчики
        SoldSale locked = sales.lockForReturn(user.storeId(), parsed.saleId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Map<Long, SoldLine> lockedById = new HashMap<>();
        locked.lines().forEach(l -> lockedById.put(l.id(), l));
        Map<Long, StockReturning.BatchInfo> batches = stock.batches(user.storeId(), batchIds(locked.lines()));
        Map<Long, PriorShares> prior = queries.priorShares(user.storeId(), parsed.itemIds());
        List<Long> itemIds = ids.nextItemIds(parsed.itemIds().size());

        List<ReturnItem.Data> items = new ArrayList<>();
        List<List<ReturnPlanner.Planned>> plans = new ArrayList<>();
        List<StockReturning.Line> stockLines = new ArrayList<>();
        List<SaleReturns.Returned> returned = new ArrayList<>();
        for (int i = 0; i < itemIds.size(); i++) {
            SoldLine line = lockedById.get(parsed.itemIds().get(i));
            BigDecimal quantity = quantities.get(i);
            ReturnMath.requireReturnable(quantity, line.quantity(), line.returnedQty(), "lines[" + i + "].quantity");
            ReturnCondition condition = parsed.conditions().get(i);
            List<ReturnPlanner.Planned> planned = ReturnPlanner.plan(
                    sources(line, batches, today, rules.blockOnExpiryDay()), quantity, condition);
            PriorShares shares = prior.getOrDefault(line.id(), PriorShares.NONE);
            BigDecimal refund = share(line.totalAmount(), line.returnedAmount(), line, quantity);
            items.add(new ReturnItem.Data(itemIds.get(i), line.id(), line.productId(), line.productName(), line.unit(),
                    quantity, condition, planned.stream().anyMatch(ReturnPlanner.Planned::forced), refund,
                    share(line.lineDiscount(), shares.lineDiscount(), line, quantity),
                    share(line.receiptDiscount(), shares.receiptDiscount(), line, quantity), line.unitCost(),
                    share(line.costAmount(), shares.cost(), line, quantity), today));
            plans.add(planned);
            stockLines.add(new StockReturning.Line(itemIds.get(i), line.productId(), line.unitCost(), planned.stream()
                    .map(p -> new StockReturning.Part(p.batchId(), p.quantity(), p.damaged())).toList()));
            returned.add(new SaleReturns.Returned(line.id(), quantity, refund, planned.stream()
                    .map(p -> new SaleReturns.ReturnedPart(p.allocationId(), p.quantity())).toList()));
        }

        var writeOff = stock.restock(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, returnId), returnId,
                stockLines);
        long number = sequence.next(user.storeId(), DocumentSequence.RETURN);
        CustomerReturn doc = CustomerReturn.posted(returnId, user.storeId(), number, locked.id(), locked.paymentMethod(),
                parsed.comment(), today, clock.now(), user.userId());
        for (int i = 0; i < items.size(); i++) {
            ReturnItem item = doc.addItem(items.get(i));
            for (ReturnPlanner.Planned part : plans.get(i)) {
                item.addAllocation(part.allocationId(), part.batchId(), part.quantity(), part.damaged());
            }
        }
        returns.saveAndFlush(doc);
        sales.recordReturned(user.storeId(), returned);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("number", number);
        details.put("saleId", locked.id());
        details.put("saleNumber", locked.number());
        details.put("refundAmount", doc.getRefundAmount().toPlainString());
        details.put("refundMethod", doc.getRefundMethod());
        details.put("lines", items.size());
        details.put("damagedWriteOffId", writeOff == null ? null : writeOff.id());
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.RETURN_POSTED)
                .entity("customer_return", returnId).change(Map.of(), details));
        return new Outcome(doc, false);
    }

    /** История возвратов: STAFF — только свои за сегодня (API.md §5.8); OWNER — все, с фильтрами. */
    @Transactional(readOnly = true)
    public Page<CustomerReturn> list(CurrentUser user, LocalDate from, LocalDate to, Long saleId, int page, int size) {
        LocalDate today = clock.today();
        LocalDate effectiveFrom = user.isOwner() ? (from == null ? LocalDate.of(2000, 1, 1) : from) : today;
        LocalDate effectiveTo = user.isOwner() ? (to == null ? LocalDate.of(9999, 12, 31) : to) : today;
        Page<CustomerReturn> result = returns.search(user.storeId(), effectiveFrom, effectiveTo,
                user.isOwner() ? null : user.userId(), saleId, PageRequest.of(page, size));
        result.forEach(r -> r.getItems().size());
        return result;
    }

    /** Карточка возврата: STAFF — только свой возврат за сегодня, иначе 404. */
    @Transactional(readOnly = true)
    public CustomerReturn get(CurrentUser user, long id) {
        CustomerReturn doc = load(user.storeId(), id);
        if (!user.isOwner() && (doc.getPostedBy() != user.userId() || !doc.getBusinessDate().equals(clock.today()))) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return doc;
    }

    /** Номер чека, ФИО оформившего, номера партий и списание брака — для ответа и квитанции. */
    public record Details(long saleNumber, LocalDate saleDate, String postedByName, Map<Long, Long> batchNumbers,
                          StockReturning.DamagedWriteOff writeOff) {
    }

    @Transactional(readOnly = true)
    public Details details(CurrentUser user, CustomerReturn doc) {
        SoldSale sale = sales.find(user.storeId(), doc.getSaleId()).orElseThrow();
        Set<Long> batchIds = new HashSet<>();
        doc.getItems().forEach(i -> i.getAllocations().forEach(a -> batchIds.add(a.getBatchId())));
        Map<Long, Long> numbers = new HashMap<>();
        stock.batches(user.storeId(), batchIds).forEach((id, b) -> numbers.put(id, b.number()));
        return new Details(sale.number(), sale.businessDate(),
                users.fullNames(user.storeId(), List.of(doc.getPostedBy())).get(doc.getPostedBy()), numbers,
                stock.damagedWriteOff(user.storeId(), doc.getId()).orElse(null));
    }

    @Transactional(readOnly = true)
    public Map<Long, String> userNames(CurrentUser user, Collection<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : users.fullNames(user.storeId(), userIds);
    }

    /** Номера чеков для списка возвратов. */
    @Transactional(readOnly = true)
    public Map<Long, Long> saleNumbers(CurrentUser user, Collection<CustomerReturn> docs) {
        Map<Long, Long> result = new HashMap<>();
        docs.stream().map(CustomerReturn::getSaleId).distinct()
                .forEach(id -> sales.find(user.storeId(), id).ifPresent(s -> result.put(id, s.number())));
        return result;
    }

    private CustomerReturn load(long storeId, long id) {
        CustomerReturn doc = returns.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        doc.getItems().forEach(i -> i.getAllocations().size());
        return doc;
    }

    private void requireStaffToday(CurrentUser user, SoldSale sale, LocalDate today) {
        if (!user.isOwner() && !sale.businessDate().equals(today)) {
            throw new BusinessException(ErrorCode.RETURN_REQUIRES_OWNER);
        }
    }

    private static BigDecimal share(BigDecimal lineValue, BigDecimal priorShares, SoldLine line, BigDecimal quantity) {
        return ReturnMath.share(lineValue, priorShares, line.quantity(), line.returnedQty(), quantity);
    }

    private static Set<Long> batchIds(List<SoldLine> lines) {
        Set<Long> result = new HashSet<>();
        lines.forEach(l -> l.parts().forEach(p -> result.add(p.batchId())));
        return result;
    }

    private static List<ReturnPlanner.Source> sources(SoldLine line, Map<Long, StockReturning.BatchInfo> batches,
                                                      LocalDate today, boolean blockOnExpiryDay) {
        List<ReturnPlanner.Source> result = new ArrayList<>();
        for (SoldPart part : line.parts()) {
            StockReturning.BatchInfo batch = batches.get(part.batchId());
            LocalDate expiry = batch == null ? null : batch.expiryDate();
            boolean expired = batch != null && batch.expiredOn(today, blockOnExpiryDay);
            result.add(new ReturnPlanner.Source(part.allocationId(), part.batchId(), expiry, expired, part.returnable()));
        }
        return result;
    }

    private static Parsed parse(Input input) {
        if (input == null || input.saleId() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "saleId");
        }
        List<LineInput> lines = input.lines() == null ? List.of() : input.lines();
        if (lines.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        if (lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        String comment = input.reasonComment() == null || input.reasonComment().isBlank() ? null
                : input.reasonComment().strip();
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "reasonComment", Map.of("max", MAX_COMMENT));
        }
        List<Long> itemIds = new ArrayList<>();
        List<BigDecimal> quantities = new ArrayList<>();
        List<ReturnCondition> conditions = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            LineInput line = lines.get(i);
            String field = "lines[" + i + "].";
            if (line == null || line.saleItemId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "saleItemId");
            }
            if (!seen.add(line.saleItemId())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, field + "saleItemId");
            }
            if (line.condition() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "condition");
            }
            // Точность по единице проверяется позже, когда известна строка продажи (BR-091)
            BigDecimal quantity = DecimalInput.parse(line.quantity(), 3, 3, ErrorCode.VALIDATION_QUANTITY_SCALE,
                    field + "quantity");
            if (quantity.signum() <= 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "quantity");
            }
            itemIds.add(line.saleItemId());
            quantities.add(quantity);
            conditions.add(line.condition());
        }
        return new Parsed(input.saleId(), comment, itemIds, quantities, conditions);
    }
}
