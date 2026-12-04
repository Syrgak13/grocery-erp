package kg.groceryerp.sales.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.api.StockReceiving;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.api.StockSelling;
import kg.groceryerp.inventory.api.StockSelling.Demand;
import kg.groceryerp.inventory.api.StockSelling.LinePlan;
import kg.groceryerp.sales.domain.DiscountType;
import kg.groceryerp.sales.domain.PaymentMethod;
import kg.groceryerp.sales.domain.Sale;
import kg.groceryerp.sales.domain.SaleItem;
import kg.groceryerp.sales.domain.SaleMath;
import kg.groceryerp.sales.persistence.SaleIds;
import kg.groceryerp.sales.persistence.SaleRepository;
import kg.groceryerp.sales.domain.SaleSummary;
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
 * Касса (FR-091–FR-099, ALGORITHMS §5.2). Проведение — одна транзакция (BR-040): ключ идемпотентности →
 * блокировки товаров и партий → распределение по FEFO → деньги чека → сверка итога с экраном кассира →
 * номер → документ, движения SALE и аудит.
 */
@Service
public class SaleService {

    public static final String DOC_TYPE = "SALE";
    static final int MAX_LINES = 100;
    static final BigDecimal MAX_QTY = new BigDecimal("9999");

    /** Строка запроса как пришла от клиента: числа — строками (CLAUDE.md, правило 1). */
    public record LineInput(Long productId, String quantity, Long manualBatchId, DiscountType discountType,
                            String discountValue, String clientUnitPrice) {
    }

    public record SaleInput(List<LineInput> lines, String receiptDiscountPct, PaymentMethod paymentMethod,
                            String cashReceived, String clientTotal) {
    }

    /** Предупреждение строки: EXPIRES_SOON (FR-145) и, только OWNER, BELOW_COST (BR-085). */
    public record Warning(int line, String code) {
    }

    /** Строка расчёта: товар, распределение по партиям, деньги. */
    public record QuoteLine(ProductSnapshot product, BigDecimal quantity, LinePlan plan, SaleMath.LineResult money) {
    }

    public record Quote(List<QuoteLine> lines, SaleMath.Result money, List<Warning> warnings) {
    }

    public record Outcome(Sale sale, boolean replayed) {
    }

    public record Filters(LocalDate from, LocalDate to, Long cashierId, PaymentMethod paymentMethod, Long number) {
    }

    /** Разобранный и проверенный запрос до блокировок. */
    private record Parsed(List<ProductSnapshot> products, List<BigDecimal> quantities, List<SaleMath.Discount> discounts,
                          BigDecimal receiptPct, List<Demand> demands) {
    }

    private final SaleRepository sales;
    private final SaleIds ids;
    private final StockSelling stock;
    private final StockReceiving receiving;
    private final ProductCatalog catalog;
    private final StoreDirectory stores;
    private final UserAccounts users;
    private final IdempotencyService idempotency;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;

    public SaleService(SaleRepository sales, SaleIds ids, StockSelling stock, StockReceiving receiving,
                       ProductCatalog catalog, StoreDirectory stores, UserAccounts users, IdempotencyService idempotency,
                       DocumentSequence sequence, AuditLog audit, BusinessClock clock) {
        this.receiving = receiving;
        this.sales = sales;
        this.ids = ids;
        this.stock = stock;
        this.catalog = catalog;
        this.stores = stores;
        this.users = users;
        this.idempotency = idempotency;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    /** POST /sales/quote: тот же расчёт без блокировок и записи (ALGORITHMS §5.2, FR-145). */
    @Transactional(readOnly = true)
    public Quote quote(CurrentUser user, SaleInput input) {
        Parsed parsed = parse(user, input);
        LocalDate today = clock.today();
        var rules = stores.saleRules(user.storeId());
        List<LinePlan> plans = stock.plan(user.storeId(), new StockSelling.Rules(today, rules.blockOnExpiryDay()),
                parsed.demands());
        return compute(user, parsed, plans, rules.staffDiscountLimitPct(), today);
    }

    @Transactional
    public Outcome post(CurrentUser user, UUID key, SaleInput input) {
        Parsed parsed = parse(user, input);
        if (input.paymentMethod() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "paymentMethod");
        }
        BigDecimal clientTotal = DecimalInput.parse(input.clientTotal(), 2, 2, ErrorCode.VALIDATION_AMOUNT, "clientTotal");
        BigDecimal cashReceived = input.paymentMethod() == PaymentMethod.CASH
                ? DecimalInput.parse(input.cashReceived(), 2, 2, ErrorCode.VALIDATION_AMOUNT, "cashReceived")
                : null;
        checkClientPrices(input, parsed);

        long saleId = ids.nextSaleId();
        var replay = idempotency.register(user.storeId(), key, "SALE",
                IdempotencyService.hash(canonical(parsed, input, clientTotal, cashReceived)), DOC_TYPE, saleId, user.userId());
        if (replay.isPresent()) {
            return new Outcome(load(user.storeId(), replay.get().documentId()), true);
        }
        List<Long> itemIds = ids.nextItemIds(parsed.demands().size());
        Map<Integer, Long> lineIds = new HashMap<>();
        for (int i = 0; i < itemIds.size(); i++) {
            lineIds.put(i + 1, itemIds.get(i));
        }
        LocalDate today = clock.today();
        var rules = stores.saleRules(user.storeId());
        List<LinePlan> plans = stock.sell(user.storeId(), user.userId(),
                new StockSelling.Rules(today, rules.blockOnExpiryDay()), new DocumentRef(DOC_TYPE, saleId),
                parsed.demands(), lineIds);
        Quote quote = compute(user, parsed, plans, rules.staffDiscountLimitPct(), today);
        SaleMath.Result money = quote.money();
        // ALGORITHMS §5.2 п. 4: итог на экране кассира должен совпасть с расчётом сервера
        if (money.total().compareTo(clientTotal) != 0) {
            throw new BusinessException(ErrorCode.PRICE_CHANGED, priceParams(parsed, money.total()));
        }
        BigDecimal change = cashReceived == null ? null : SaleMath.change(money.total(), cashReceived);

        long number = sequence.next(user.storeId(), DocumentSequence.SALE);
        Sale sale = Sale.posted(saleId, user.storeId(), number, user.userId(), input.paymentMethod(), money,
                parsed.receiptPct(), cashReceived, change, today, clock.now());
        int manualBatches = 0;
        for (int i = 0; i < quote.lines().size(); i++) {
            QuoteLine line = quote.lines().get(i);
            SaleMath.Discount discount = parsed.discounts().get(i);
            boolean manualDiscount = line.money().lineDiscount().signum() > 0 || line.money().receiptDiscount().signum() > 0;
            SaleItem item = sale.addItem(new SaleItem.Data(itemIds.get(i), i + 1, line.product().id(), line.product().name(),
                    line.product().unit(), line.quantity(), line.product().retailPrice(),
                    discount == null ? null : discount.type(), discount == null ? null : discount.value(),
                    manualDiscount ? user.userId() : null, line.plan().unitCost(), line.money(), today));
            for (StockSelling.Part part : line.plan().parts()) {
                item.addAllocation(part.batchId(), part.quantity(), price(line.product(), part), part.manual());
                if (part.manual()) {
                    manualBatches++;
                }
            }
        }
        sales.saveAndFlush(sale);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("number", number);
        details.put("total", money.total().toPlainString());
        details.put("discount", money.discount().toPlainString());
        details.put("paymentMethod", input.paymentMethod().name());
        details.put("manualBatches", manualBatches);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.SALE_POSTED)
                .entity("sale", saleId).change(Map.of(), details));
        return new Outcome(sale, false);
    }

    /** FR-099: STAFF — только свои продажи за сегодня; OWNER — все, с фильтрами. */
    @Transactional(readOnly = true)
    public Page<Sale> list(CurrentUser user, Filters filters, int page, int size) {
        Filters effective = user.isOwner() ? filters
                : new Filters(clock.today(), clock.today(), user.userId(), filters.paymentMethod(), filters.number());
        LocalDate from = effective.from() == null ? LocalDate.of(2000, 1, 1) : effective.from();
        LocalDate to = effective.to() == null ? LocalDate.of(9999, 12, 31) : effective.to();
        Page<Sale> result = sales.search(user.storeId(), from, to, effective.cashierId(),
                effective.paymentMethod(), effective.number(), PageRequest.of(page, size));
        result.forEach(s -> s.getItems().size());
        return result;
    }

    /** Чужой чек для STAFF (не свой или не сегодняшний) — 404, как чужой магазин (AC-POS-08). */
    @Transactional(readOnly = true)
    public Sale get(CurrentUser user, long id) {
        Sale sale = load(user.storeId(), id);
        if (!user.isOwner() && (sale.getCashierId() != user.userId() || !sale.getBusinessDate().equals(clock.today()))) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return sale;
    }

    /** FR-158: число и сумма своих чеков за сегодня. */
    @Transactional(readOnly = true)
    public SaleSummary mySummary(CurrentUser user) {
        return sales.summary(user.storeId(), user.userId(), clock.today());
    }

    @Transactional(readOnly = true)
    public Map<Long, String> cashierNames(CurrentUser user, List<Sale> list) {
        return users.fullNames(user.storeId(), list.stream().map(Sale::getCashierId).distinct().toList());
    }

    /** Короткие номера партий для показа в чеке (FR-065); продажа хранит id партии (BR-035). */
    @Transactional(readOnly = true)
    public Map<Long, Long> batchNumbers(CurrentUser user, Sale sale) {
        List<Long> batchIds = sale.getItems().stream().flatMap(i -> i.getAllocations().stream())
                .map(a -> a.getBatchId()).distinct().toList();
        return batchIds.isEmpty() ? Map.of() : receiving.batchNumbers(user.storeId(), batchIds);
    }

    private Sale load(long storeId, long id) {
        Sale sale = sales.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        sale.getItems().forEach(i -> i.getAllocations().size());
        return sale;
    }

    private Parsed parse(CurrentUser user, SaleInput input) {
        List<LineInput> lines = input == null || input.lines() == null ? List.of() : input.lines();
        if (lines.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        if (lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        List<Long> productIds = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            LineInput line = lines.get(i);
            if (line == null || line.productId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines[" + i + "].productId");
            }
            productIds.add(line.productId());
        }
        Map<Long, ProductSnapshot> found = catalog.snapshots(user.storeId(), productIds);
        List<ProductSnapshot> products = new ArrayList<>();
        List<BigDecimal> quantities = new ArrayList<>();
        List<SaleMath.Discount> discounts = new ArrayList<>();
        List<Demand> demands = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            LineInput line = lines.get(i);
            String field = "lines[" + i + "].";
            ProductSnapshot product = found.get(line.productId());
            if (product == null) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "productId");
            }
            if (!product.active()) {
                throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, field + "productId");
            }
            BigDecimal quantity = DecimalInput.quantity(line.quantity(), product.unit(), field + "quantity");
            if (quantity.signum() <= 0 || quantity.compareTo(MAX_QTY) > 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "quantity",
                        Map.of("min", "PCS".equals(product.unit()) ? "1" : "0.001", "max", "9999"));
            }
            SaleMath.Discount discount = null;
            if (line.discountType() != null) {
                discount = new SaleMath.Discount(line.discountType(), DecimalInput.parse(line.discountValue(), 2, 2,
                        ErrorCode.VALIDATION_AMOUNT, field + "discount.value"));
            }
            products.add(product);
            quantities.add(quantity);
            discounts.add(discount);
            demands.add(new Demand(i + 1, product.id(), quantity, line.manualBatchId()));
        }
        BigDecimal receiptPct = input.receiptDiscountPct() == null || input.receiptDiscountPct().isBlank() ? null
                : DecimalInput.parse(input.receiptDiscountPct(), 2, 2, ErrorCode.VALIDATION_AMOUNT, "receiptDiscountPct");
        if (receiptPct != null && receiptPct.signum() == 0) {
            receiptPct = null;
        }
        return new Parsed(products, quantities, discounts, receiptPct, demands);
    }

    private Quote compute(CurrentUser user, Parsed parsed, List<LinePlan> plans, BigDecimal staffLimit, LocalDate today) {
        List<SaleMath.LineInput> inputs = new ArrayList<>();
        for (int i = 0; i < plans.size(); i++) {
            ProductSnapshot product = parsed.products().get(i);
            List<SaleMath.Part> parts = plans.get(i).parts().stream()
                    .map(p -> new SaleMath.Part(p.quantity(), price(product, p))).toList();
            inputs.add(new SaleMath.LineInput(product.retailPrice(), parsed.quantities().get(i), parts,
                    parsed.discounts().get(i), plans.get(i).unitCost()));
        }
        SaleMath.Result money = SaleMath.calculate(inputs, parsed.receiptPct(),
                new SaleMath.Actor(user.isOwner(), staffLimit));
        List<QuoteLine> lines = new ArrayList<>();
        List<Warning> warnings = new ArrayList<>();
        for (int i = 0; i < plans.size(); i++) {
            SaleMath.LineResult lineMoney = money.lines().get(i);
            lines.add(new QuoteLine(parsed.products().get(i), parsed.quantities().get(i), plans.get(i), lineMoney));
            boolean expiresSoon = plans.get(i).parts().stream()
                    .anyMatch(p -> p.expiryDate() != null && !p.expiryDate().isAfter(today.plusDays(1)));
            if (expiresSoon) {
                warnings.add(new Warning(i, "EXPIRES_SOON"));
            }
            if (user.isOwner() && lineMoney.belowCost()) {
                warnings.add(new Warning(i, "BELOW_COST"));
            }
        }
        return new Quote(lines, money, warnings);
    }

    /** Цена части: меньшая из розничной и уценки партии (BR-084). */
    private static BigDecimal price(ProductSnapshot product, StockSelling.Part part) {
        return part.markdownPrice() == null ? product.retailPrice() : part.markdownPrice().min(product.retailPrice());
    }

    /** ALGORITHMS §5.2 п. 4: цену берёт сервер; цена клиента только сверяется (AC-POS-07). */
    private static void checkClientPrices(SaleInput input, Parsed parsed) {
        boolean changed = false;
        for (int i = 0; i < parsed.products().size(); i++) {
            String field = "lines[" + i + "].clientUnitPrice";
            BigDecimal client = DecimalInput.parse(input.lines().get(i).clientUnitPrice(), 2, 2, ErrorCode.VALIDATION_AMOUNT,
                    field);
            if (client.compareTo(parsed.products().get(i).retailPrice()) != 0) {
                changed = true;
            }
        }
        if (changed) {
            throw new BusinessException(ErrorCode.PRICE_CHANGED, priceParams(parsed, null));
        }
    }

    private static Map<String, Object> priceParams(Parsed parsed, BigDecimal total) {
        List<Map<String, Object>> prices = new ArrayList<>();
        for (int i = 0; i < parsed.products().size(); i++) {
            ProductSnapshot product = parsed.products().get(i);
            prices.add(Map.of("line", i, "productId", product.id(), "price", product.retailPrice().toPlainString()));
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("lines", prices);
        if (total != null) {
            params.put("total", total.toPlainString());
        }
        return params;
    }

    private static String canonical(Parsed parsed, SaleInput input, BigDecimal clientTotal, BigDecimal cashReceived) {
        StringBuilder text = new StringBuilder("sale");
        for (int i = 0; i < parsed.demands().size(); i++) {
            Demand demand = parsed.demands().get(i);
            SaleMath.Discount discount = parsed.discounts().get(i);
            text.append('|').append(demand.productId()).append(';').append(demand.quantity().toPlainString()).append(';')
                    .append(Objects.toString(demand.manualBatchId(), "")).append(';')
                    .append(discount == null ? "" : discount.type() + ":" + discount.value().toPlainString()).append(';')
                    .append(input.lines().get(i).clientUnitPrice());
        }
        text.append("|pct=").append(parsed.receiptPct() == null ? "" : parsed.receiptPct().toPlainString())
                .append("|pay=").append(input.paymentMethod())
                .append("|cash=").append(cashReceived == null ? "" : cashReceived.toPlainString())
                .append("|total=").append(clientTotal.toPlainString());
        return text.toString();
    }
}
