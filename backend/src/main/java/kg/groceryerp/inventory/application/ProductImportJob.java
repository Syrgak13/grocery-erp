package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import kg.groceryerp.catalog.api.ProductImport;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Импорт товаров и начальных остатков из CSV (FR-027, AC-CAT-08). Всё или ничего: проверяются все строки,
 * любая ошибка — 422 IMPORT_INVALID со списком «строка, поле, код», и ничего не создаётся.
 * Начальный остаток — партия OPENING_BALANCE и движение RECEIPT (средняя по BR-001).
 */
@Service
public class ProductImportJob {

    public static final String DOC_TYPE = "PRODUCT_IMPORT";
    public static final int MAX_ROWS = 5000;
    static final int MAX_REPORTED_ERRORS = 500;
    static final BigDecimal MAX_QUANTITY = new BigDecimal("999999");
    static final BigDecimal MAX_UNIT_COST = new BigDecimal("1000000");
    static final DateTimeFormatter RU_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu");

    /** Колонки шаблона: заголовок в файле → поле. Порядок колонок в файле может быть любым. */
    public static final Map<String, String> COLUMNS;

    static {
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("название", "name");
        columns.put("категория", "category");
        columns.put("единица", "unit");
        columns.put("цена продажи", "retailPrice");
        columns.put("учёт сроков", "trackExpiry");
        columns.put("срок годности, дней", "shelfLifeDays");
        columns.put("штрихкод", "barcode");
        columns.put("начальный остаток", "openingQty");
        columns.put("себестоимость единицы", "openingUnitCost");
        columns.put("годен до", "openingExpiry");
        COLUMNS = java.util.Collections.unmodifiableMap(columns);
    }

    public record Result(int rows, int products, int openingBalances, Long importNumber, boolean dryRun) {
    }

    private record Opening(BigDecimal quantity, BigDecimal unitCost, LocalDate expiry) {
    }

    private final ProductImport catalog;
    private final StockLedger ledger;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;

    public ProductImportJob(ProductImport catalog, StockLedger ledger, DocumentSequence sequence, AuditLog audit,
                            BusinessClock clock) {
        this.catalog = catalog;
        this.ledger = ledger;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    /** Шаблон: заголовок и пример строки, разделитель «;» (так открывает Excel с русской локалью). */
    public static String template() {
        return "﻿" + String.join(";", headerNames()) + "\r\n"
                + "Молоко 3,2% 1 л;Молочные/Молоко;шт;95.00;да;10;4870001234567;24;72.5000;20.12.2026\r\n";
    }

    private static List<String> headerNames() {
        return COLUMNS.keySet().stream().map(h -> h.substring(0, 1).toUpperCase(Locale.ROOT) + h.substring(1)).toList();
    }

    @Transactional
    public Result run(CurrentUser user, byte[] file, boolean dryRun) {
        List<List<String>> table = ImportCsv.parse(file);
        if (table == null) {
            throw invalid(List.of(Map.of("row", 1, "field", "file", "code", ErrorCode.VALIDATION_FORMAT.name())));
        }
        if (table.size() < 2) {
            throw invalid(List.of(Map.of("row", 1, "field", "file", "code", ErrorCode.VALIDATION_REQUIRED.name())));
        }
        if (table.size() - 1 > MAX_ROWS) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "file", Map.of("max", MAX_ROWS));
        }
        Map<String, Integer> index = headerIndex(table.getFirst());
        List<Map<String, Object>> errors = new ArrayList<>();
        for (String required : List.of("name", "unit", "retailPrice")) {
            if (!index.containsKey(required)) {
                errors.add(Map.of("row", 1, "field", required, "code", ErrorCode.VALIDATION_REQUIRED.name()));
            }
        }
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        List<ProductImport.Row> rows = new ArrayList<>();
        Map<Integer, List<String>> raw = new HashMap<>();
        for (int i = 1; i < table.size(); i++) {
            List<String> cells = table.get(i);
            int line = i + 1;
            if (cells.stream().allMatch(String::isBlank)) {
                continue;
            }
            raw.put(line, cells);
            rows.add(new ProductImport.Row(line, cell(cells, index, "name"), cell(cells, index, "category"),
                    cell(cells, index, "unit"), decimalComma(cell(cells, index, "retailPrice")), cell(cells, index, "trackExpiry"),
                    cell(cells, index, "shelfLifeDays"), cell(cells, index, "barcode")));
        }
        if (rows.isEmpty()) {
            throw invalid(List.of(Map.of("row", 2, "field", "file", "code", ErrorCode.VALIDATION_REQUIRED.name())));
        }
        ProductImport.Checked checked = catalog.check(user.storeId(), rows);
        checked.errors().forEach(e -> errors.add(Map.of("row", e.line(), "field", e.field(), "code", e.code())));
        LocalDate today = clock.today();
        Map<Integer, Opening> openings = new LinkedHashMap<>();
        for (ProductImport.Row row : rows) {
            List<String> cells = raw.get(row.line());
            Opening opening = opening(row.line(), cell(cells, index, "openingQty"), cell(cells, index, "openingUnitCost"),
                    cell(cells, index, "openingExpiry"), checked.units().get(row.line()),
                    Boolean.TRUE.equals(checked.trackExpiry().get(row.line())), today, errors);
            if (opening != null) {
                openings.put(row.line(), opening);
            }
        }
        if (!errors.isEmpty()) {
            errors.sort(java.util.Comparator.comparingInt(e -> (Integer) e.get("row")));
            throw invalid(errors);
        }
        if (dryRun) {
            return new Result(rows.size(), rows.size(), openings.size(), null, true);
        }

        Map<Integer, Long> productIds = catalog.create(user, rows);
        Long number = null;
        if (!openings.isEmpty()) {
            // Товары только что созданы этой транзакцией и другим не видны — номер можно взять до блокировок
            number = sequence.next(user.storeId(), DocumentSequence.PRODUCT_IMPORT);
            List<Long> ids = openings.keySet().stream().map(productIds::get).toList();
            StockSession session = ledger.open(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, number), ids,
                    List.of(), false);
            for (var entry : openings.entrySet()) {
                Opening o = entry.getValue();
                session.createBatch(productIds.get(entry.getKey()), Batch.SOURCE_OPENING_BALANCE, number, o.expiry(),
                        o.quantity(), o.unitCost(), MovementType.RECEIPT, null);
            }
            ledger.close(session);
        }
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PRODUCTS_IMPORTED)
                .change(null, Map.of("products", rows.size(), "openingBalances", openings.size(),
                        "importNumber", number == null ? "" : number)));
        return new Result(rows.size(), rows.size(), openings.size(), number, false);
    }

    private static Opening opening(int line, String qtyText, String costText, String expiryText, String unit,
                                   boolean trackExpiry, LocalDate today, List<Map<String, Object>> errors) {
        boolean hasQty = qtyText != null && !qtyText.isBlank();
        boolean hasCost = costText != null && !costText.isBlank();
        boolean hasExpiry = expiryText != null && !expiryText.isBlank();
        if (!hasQty) {
            if (hasCost || hasExpiry) {
                errors.add(rowError(line, "openingQty", ErrorCode.VALIDATION_REQUIRED));
            }
            return null;
        }
        BigDecimal quantity = null;
        BigDecimal cost = null;
        LocalDate expiry = null;
        if (unit != null) {
            try {
                quantity = DecimalInput.quantity(qtyText.replace(',', '.'), unit, "openingQty");
                if (quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0) {
                    errors.add(rowError(line, "openingQty", ErrorCode.VALIDATION_RANGE));
                    quantity = null;
                }
            } catch (BusinessException e) {
                errors.add(rowError(line, "openingQty", e.code()));
            }
        }
        if (!hasCost) {
            errors.add(rowError(line, "openingUnitCost", ErrorCode.VALIDATION_REQUIRED));
        } else {
            try {
                cost = DecimalInput.parse(costText.replace(',', '.'), 4, 4, ErrorCode.VALIDATION_AMOUNT, "openingUnitCost");
                if (cost.signum() < 0 || cost.compareTo(MAX_UNIT_COST) > 0) {
                    errors.add(rowError(line, "openingUnitCost", ErrorCode.VALIDATION_RANGE));
                    cost = null;
                }
            } catch (BusinessException e) {
                errors.add(rowError(line, "openingUnitCost", e.code()));
            }
        }
        if (trackExpiry && !hasExpiry) {
            errors.add(rowError(line, "openingExpiry", ErrorCode.EXPIRY_REQUIRED));
        } else if (!trackExpiry && hasExpiry) {
            errors.add(rowError(line, "openingExpiry", ErrorCode.EXPIRY_NOT_ALLOWED));
        } else if (hasExpiry) {
            expiry = date(expiryText.strip());
            if (expiry == null) {
                errors.add(rowError(line, "openingExpiry", ErrorCode.VALIDATION_FORMAT));
            } else if (expiry.isBefore(today)) {
                errors.add(rowError(line, "openingExpiry", ErrorCode.EXPIRED_ON_RECEIPT));
                expiry = null;
            }
        }
        if (quantity == null || cost == null || (trackExpiry && expiry == null)) {
            return null;
        }
        return new Opening(quantity, cost, expiry);
    }

    private static LocalDate date(String text) {
        for (DateTimeFormatter format : List.of(RU_DATE, DateTimeFormatter.ISO_LOCAL_DATE)) {
            try {
                return LocalDate.parse(text, format.withResolverStyle(java.time.format.ResolverStyle.STRICT));
            } catch (DateTimeParseException e) {
                // следующий формат
            }
        }
        return null;
    }

    private static Map<String, Integer> headerIndex(List<String> header) {
        Map<String, String> columns = new HashMap<>();
        COLUMNS.forEach((name, field) -> columns.put(normalize(name), field));
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String key = columns.get(normalize(header.get(i)));
            if (key != null) {
                index.putIfAbsent(key, i);
            }
        }
        return index;
    }

    private static String normalize(String header) {
        return header.strip().toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    private static String cell(List<String> cells, Map<String, Integer> index, String field) {
        Integer i = index.get(field);
        if (i == null || i >= cells.size()) {
            return null;
        }
        String value = cells.get(i).strip();
        return value.isEmpty() ? null : value;
    }

    /** В русской локали Excel пишет «95,00»: запятая как десятичный знак допускается. */
    private static String decimalComma(String value) {
        return value == null ? null : value.replace(',', '.');
    }

    private static Map<String, Object> rowError(int line, String field, ErrorCode code) {
        return Map.of("row", line, "field", field, "code", code.name());
    }

    private static BusinessException invalid(List<Map<String, Object>> errors) {
        List<Map<String, Object>> shown = errors.size() > MAX_REPORTED_ERRORS ? errors.subList(0, MAX_REPORTED_ERRORS) : errors;
        return new BusinessException(ErrorCode.IMPORT_INVALID,
                Map.of("errorCount", errors.size(), "errors", List.copyOf(shown)));
    }
}
