package kg.groceryerp.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiClient.Response;
import kg.groceryerp.support.MutableClock;
import kg.groceryerp.support.TestClockConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Демо-данные и данные для нагрузочного теста (NFR-060, план Фазы 6). Не тест: имя без суффикса Test/IT,
 * в обычную сборку не входит. Запуск — {@code infra/demo/generate.sh} против базы стека.
 *
 * <p>Магазин заполняется через настоящий API приложения (тот же код, что у пользователя), поэтому остатки,
 * себестоимость, движения и аудит согласованы. Часы приложения сдвигаются в прошлое и идут день за днём:
 * приёмки по потребности, продажи с 08:00 до 22:00 тремя кассирами, возвраты, еженедельное списание
 * просрочки, ежемесячные расходы и изменения цен. Последний день истории — вчера.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestClockConfig.class)
class DemoDataGeneration {

    private static final ZoneId BISHKEK = ZoneId.of("Asia/Bishkek");
    private static final String PASSWORD = System.getProperty("demo.password", "Demo-Bereke-2026");
    private static final String LOGIN = System.getProperty("demo.login", "demo");
    private static final int DAYS = Integer.getInteger("demo.days", 1095);
    private static final int PRODUCTS = Integer.getInteger("demo.products", 5000);
    private static final int SALES_PER_DAY = Integer.getInteger("demo.sales-per-day", 300);
    private static final int THREADS = Integer.getInteger("demo.threads", 6);
    private static final long SEED = Long.getLong("demo.seed", 2026L);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> required("demo.jdbc-url"));
        registry.add("spring.datasource.username", () -> System.getProperty("demo.app-user", "grocery_app"));
        registry.add("spring.datasource.password", () -> required("demo.app-password"));
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "16");
        registry.add("spring.flyway.user", () -> System.getProperty("demo.owner-user", "grocery_owner"));
        registry.add("spring.flyway.password", () -> required("demo.owner-password"));
        registry.add("grocery.security.jwt.current-secret", () -> java.util.Base64.getEncoder()
                .encodeToString(UUID.randomUUID().toString().substring(0, 32).getBytes()));
        // Только этот процесс-генератор: вход раз в день и без лимита частоты
        registry.add("grocery.security.jwt.access-token-ttl", () -> "20h");
        registry.add("grocery.security.login.rate-limit-per-minute", () -> "1000000");
        registry.add("logging.level.kg.groceryerp.shared.web.RequestIdFilter", () -> "WARN");
        registry.add("spring.task.scheduling.enabled", () -> "false");
    }

    private static String required(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Не задано -D" + name);
        }
        return value;
    }

    @LocalServerPort
    int port;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    private ApiClient api;
    private final Random random = new Random(SEED);
    private final List<Product> products = new ArrayList<>();
    private final Map<Long, Product> byId = new HashMap<>();
    private final Map<Long, BigDecimal> available = new ConcurrentHashMap<>();
    private final AtomicLong sales = new AtomicLong();
    private final AtomicLong failedSales = new AtomicLong();
    private final AtomicLong batches = new AtomicLong();
    private long storeId;
    private double weightSum;
    private double[] cumulative;

    /** Товарная группа: доля ассортимента, срок годности, вес спроса, наценка, поставщики. */
    private record Group(String category, String[] names, double share, int shelfLifeDays, int coverDays,
                         double popularity, boolean weighed, int minPrice, int maxPrice, String[] suppliers) {
    }

    private static final class Product {
        long id;
        long version;
        String name;
        Group group;
        BigDecimal price;
        double demandPerDay;
        double weight;
        long supplierId;
        long categoryId;
        String barcode;
    }

    private static final List<Group> GROUPS = List.of(
            new Group("Хлеб и выпечка", new String[] {"Хлеб белый", "Хлеб ржаной", "Лепёшка", "Батон", "Булочка с маком",
                    "Самса", "Боорсок"}, 0.004, 3, 2, 30, false, 25, 60, new String[] {"Нан-Ордо", "Пекарня «Береке»"}),
            new Group("Молочные продукты", new String[] {"Молоко 2,5% 1 л", "Молоко 3,2% 0,9 л", "Кефир 1 л", "Айран 0,5 л",
                    "Сметана 20% 400 г", "Творог 5% 200 г", "Йогурт клубничный", "Чалап 1 л", "Ряженка 0,5 л",
                    "Масло сливочное 200 г"}, 0.02, 10, 6, 12, false, 45, 260,
                    new String[] {"Бишкек Сут", "Ак-Суу молоко", "Шоро"}),
            new Group("Мясо и колбасы", new String[] {"Колбаса варёная", "Сосиски молочные", "Колбаса копчёная",
                    "Фарш говяжий", "Куриное филе", "Казы"}, 0.012, 7, 5, 6, true, 280, 900,
                    new String[] {"Мясокомбинат «Ала-Тоо»", "Куриный двор"}),
            new Group("Овощи и фрукты", new String[] {"Картофель", "Лук репчатый", "Морковь", "Помидоры", "Огурцы",
                    "Яблоки", "Бананы", "Апельсины"}, 0.006, 12, 6, 15, true, 30, 220,
                    new String[] {"Ош-базар оптом", "Дордой фрукты"}),
            new Group("Бакалея", new String[] {"Рис девзира 1 кг", "Гречка 900 г", "Мука 2 кг", "Сахар 1 кг",
                    "Макароны 400 г", "Масло подсолнечное 1 л", "Соль 1 кг", "Чай чёрный 100 г", "Овсянка 500 г"},
                    0.33, 365, 120, 1, false, 40, 450, new String[] {"Азия Трейд", "Бакалея-Опт", "Нур-Ак"}),
            new Group("Напитки", new String[] {"Вода 1,5 л", "Сок яблочный 1 л", "Лимонад 1 л", "Кола 1,5 л",
                    "Квас 1 л", "Минеральная вода 0,5 л"}, 0.18, 180, 90, 2, false, 30, 180,
                    new String[] {"Шоро", "Напитки Азии", "Арашан"}),
            new Group("Сладости", new String[] {"Печенье", "Шоколад 90 г", "Конфеты 200 г", "Вафли", "Пряники",
                    "Зефир"}, 0.2, 240, 90, 1.5, false, 35, 350, new String[] {"Кондитер-КГ", "Азия Трейд"}),
            new Group("Бытовая химия", new String[] {"Мыло", "Шампунь 400 мл", "Средство для посуды", "Стиральный порошок",
                    "Зубная паста"}, 0.248, 0, 120, 0.5, false, 40, 600, new String[] {"Чистый дом", "Бакалея-Опт"}));

    @Test
    void generate() throws Exception {
        api = new ApiClient(port);
        LocalDate first = LocalDate.now(BISHKEK).minusDays(DAYS);
        Instant started = Instant.now();
        setClock(first, LocalTime.of(8, 0));
        var owner = register();
        storeId = owner.storeId();
        var cashiers = List.of(api.createActiveStaff(owner, LOGIN + ".kassa1"),
                api.createActiveStaff(owner, LOGIN + ".kassa2"));
        Map<String, Long> suppliers = createSuppliers(owner.accessToken());
        createProducts(owner.accessToken(), suppliers);
        Map<String, Long> expenseCategories = expenseCategories(owner.accessToken());
        log("магазин %d: %d товаров, %d поставщиков, %d дн. с %s", storeId, products.size(), suppliers.size(), DAYS, first);

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int day = 0; day < DAYS; day++) {
                LocalDate date = first.plusDays(day);
                setClock(date, LocalTime.of(7, 30));
                String ownerToken = api.loginOk(LOGIN, PASSWORD).accessToken();
                List<String> tokens = new ArrayList<>(List.of(ownerToken));
                for (int i = 1; i <= 2; i++) {
                    tokens.add(api.loginOk(LOGIN + ".kassa" + i, ApiClient.STRONG_PASSWORD).accessToken());
                }
                refreshAvailable(date);
                if (date.getDayOfMonth() == 1) {
                    monthly(ownerToken, date, expenseCategories, day > 0);
                }
                setClock(date, LocalTime.of(8, 0));
                receive(ownerToken, date);
                sellDay(pool, tokens, date);
                if (day > 0 && random.nextDouble() < 0.6) {
                    setClock(date, LocalTime.of(21, 30));
                    customerReturn(ownerToken, date.minusDays(1));
                }
                if (date.getDayOfWeek().getValue() == 7) {
                    setClock(date, LocalTime.of(22, 0));
                    writeOffExpired(ownerToken);
                }
                if (day % 30 == 29) {
                    log("день %d/%d (%s): чеков %d, отказов %d, партий %d, прошло %s", day + 1, DAYS, date, sales.get(),
                            failedSales.get(), batches.get(), Duration.between(started, Instant.now()).withNanos(0));
                }
            }
        } finally {
            pool.shutdownNow();
            clock.reset();
        }
        log("готово: чеков %d, отказов %d, партий %d за %s. Вход: %s / %s", sales.get(), failedSales.get(),
                batches.get(), Duration.between(started, Instant.now()).withNanos(0), LOGIN, PASSWORD);
        if (failedSales.get() > sales.get() / 50) {
            throw new IllegalStateException("Слишком много отклонённых чеков: " + failedSales.get());
        }
    }

    // ---------- справочники ----------

    private ApiClient.Session register() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("storeName", "Магазин «Береке»");
        body.put("address", "Бишкек, ул. Ахунбаева, 120");
        body.put("ownerFullName", "Айгуль Токтосунова");
        body.put("login", LOGIN);
        body.put("password", PASSWORD);
        body.put("acceptTerms", true);
        Response response = api.post("/api/v1/stores/register", null, body);
        ok(response, 201, "регистрация");
        return api.loginOk(LOGIN, PASSWORD);
    }

    private Map<String, Long> createSuppliers(String token) {
        Map<String, Long> ids = new LinkedHashMap<>();
        for (Group group : GROUPS) {
            for (String name : group.suppliers()) {
                if (!ids.containsKey(name)) {
                    Response response = api.post("/api/v1/suppliers", token, Map.of("name", name,
                            "phone", "+996 555 " + (100000 + ids.size() * 7919 % 900000)));
                    ok(response, 201, "поставщик");
                    ids.put(name, response.body().path("supplier").path("id").asLong());
                }
            }
        }
        return ids;
    }

    private void createProducts(String token, Map<String, Long> suppliers) {
        int serial = 0;
        for (Group group : GROUPS) {
            Response category = api.post("/api/v1/categories", token, Map.of("name", group.category()));
            ok(category, 201, "категория");
            long categoryId = category.body().path("id").asLong();
            int count = Math.max(group.names().length, (int) Math.round(PRODUCTS * group.share()));
            for (int i = 0; i < count; i++) {
                Product p = new Product();
                String base = group.names()[i % group.names().length];
                int variant = i / group.names().length;
                p.name = variant == 0 ? base : base + " №" + (variant + 1);
                p.group = group;
                p.categoryId = categoryId;
                p.price = BigDecimal.valueOf(group.minPrice() + random.nextInt(group.maxPrice() - group.minPrice() + 1))
                        .setScale(2, RoundingMode.HALF_UP);
                p.barcode = ean13("470" + String.format("%09d", ++serial));
                p.supplierId = suppliers.get(group.suppliers()[random.nextInt(group.suppliers().length)]);
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("name", p.name);
                body.put("categoryId", categoryId);
                body.put("unit", group.weighed() ? "KG" : "PCS");
                body.put("retailPrice", p.price.toPlainString());
                body.put("trackExpiry", group.shelfLifeDays() > 0);
                if (group.shelfLifeDays() > 0) {
                    body.put("shelfLifeDays", group.shelfLifeDays());
                }
                body.put("barcodes", List.of(p.barcode));
                Response response = api.post("/api/v1/products", token, body);
                ok(response, 201, "товар " + p.name);
                p.id = response.body().path("id").asLong();
                p.version = response.body().path("version").asLong();
                products.add(p);
                byId.put(p.id, p);
            }
        }
        // Спрос по закону Ципфа внутри групп: немногие товары продаются часто, большинство — редко
        double unitsPerDay = SALES_PER_DAY * 3.2;
        for (Product p : products) {
            p.weight = p.group.popularity() / Math.pow(1 + random.nextInt(products.size()), 0.6);
            weightSum += p.weight;
        }
        cumulative = new double[products.size()];
        double running = 0;
        for (int i = 0; i < products.size(); i++) {
            Product p = products.get(i);
            p.demandPerDay = unitsPerDay * p.weight / weightSum;
            running += p.weight;
            cumulative[i] = running;
        }
    }

    private Map<String, Long> expenseCategories(String token) {
        Map<String, Long> ids = new HashMap<>();
        var list = api.get("/api/v1/expense-categories", token).body();
        for (var node : list.isArray() ? list : list.path("items")) {
            ids.put(node.path("name").asString(), node.path("id").asLong());
        }
        for (String name : List.of("Аренда", "Зарплата", "Коммунальные услуги", "Связь и интернет")) {
            if (!ids.containsKey(name)) {
                Response response = api.post("/api/v1/expense-categories", token, Map.of("name", name));
                ok(response, 201, "категория расхода");
                ids.put(name, response.body().path("id").asLong());
            }
        }
        return ids;
    }

    // ---------- день магазина ----------

    private void refreshAvailable(LocalDate today) {
        available.clear();
        jdbc.query("""
                select product_id, sum(qty_on_hand) from batch
                 where store_id = ? and status = 'ACTIVE' and qty_on_hand > 0
                   and (expiry_date is null or expiry_date > ?)
                 group by product_id
                """, rs -> {
                    available.put(rs.getLong(1), rs.getBigDecimal(2));
                }, storeId, today);
    }

    /** Приёмка: товары, которых осталось меньше чем на половину запаса, дозаказываются у своего поставщика. */
    private void receive(String token, LocalDate today) {
        Map<Long, List<Map<String, Object>>> bySupplier = new LinkedHashMap<>();
        for (Product p : products) {
            double cover = p.group.coverDays();
            double have = available.getOrDefault(p.id, BigDecimal.ZERO).doubleValue();
            if (have > p.demandPerDay * cover / 2 && have >= 1) {
                continue;
            }
            double need = Math.max(p.demandPerDay * cover - have, p.group.weighed() ? 2 : 2);
            BigDecimal quantity = p.group.weighed()
                    ? BigDecimal.valueOf(Math.ceil(need * 2) / 2).setScale(3, RoundingMode.HALF_UP)
                    : BigDecimal.valueOf(Math.ceil(need)).setScale(0, RoundingMode.HALF_UP);
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("productId", p.id);
            line.put("quantity", quantity.toPlainString());
            line.put("unitCost", p.price.multiply(new BigDecimal("0.78")).setScale(4, RoundingMode.HALF_UP).toPlainString());
            if (p.group.shelfLifeDays() > 0) {
                int life = Math.max(2, p.group.shelfLifeDays() - random.nextInt(Math.max(1, p.group.shelfLifeDays() / 5)));
                line.put("expiryDate", today.plusDays(life).toString());
            }
            bySupplier.computeIfAbsent(p.supplierId, k -> new ArrayList<>()).add(line);
            available.merge(p.id, quantity, BigDecimal::add);
        }
        for (var entry : bySupplier.entrySet()) {
            List<Map<String, Object>> lines = entry.getValue();
            for (int from = 0; from < lines.size(); from += 150) {
                List<Map<String, Object>> chunk = lines.subList(from, Math.min(lines.size(), from + 150));
                Response draft = api.post("/api/v1/purchases", token, Map.of("supplierId", entry.getKey(),
                        "invoiceNumber", "N-" + today.toString().replace("-", "") + "-" + entry.getKey(),
                        "lines", chunk));
                ok(draft, 201, "черновик приёмки");
                Response posted = api.send("POST", "/api/v1/purchases/" + draft.body().path("id").asLong() + "/post",
                        token, Map.of("confirmSuspiciousExpiry", true), key());
                ok(posted, 200, "проведение приёмки");
                batches.addAndGet(chunk.size());
            }
        }
    }

    private void sellDay(ExecutorService pool, List<String> tokens, LocalDate date) throws Exception {
        int hours = 14;
        for (int hour = 0; hour < hours; hour++) {
            setClock(date, LocalTime.of(8 + hour, random.nextInt(50)));
            // Пик вечером: 18:00–21:00 вдвое больше покупателей
            int inHour = (int) Math.round(SALES_PER_DAY * (hour >= 10 && hour <= 12 ? 2.0 : 1.0) / (hours + 3));
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < inHour; i++) {
                String token = tokens.get(random.nextDouble() < 0.3 ? 0 : 1 + random.nextInt(tokens.size() - 1));
                List<Map<String, Object>> lines = basket();
                boolean card = random.nextDouble() < 0.35;
                futures.add(pool.submit(() -> sell(token, lines, card)));
            }
            for (Future<?> future : futures) {
                future.get();
            }
        }
    }

    private List<Map<String, Object>> basket() {
        int size = 1 + (int) Math.min(11, Math.round(-Math.log(1 - random.nextDouble()) * 2.2));
        Map<Long, Map<String, Object>> lines = new LinkedHashMap<>();
        for (int attempt = 0; attempt < size * 4 && lines.size() < size; attempt++) {
            Product p = pick();
            if (lines.containsKey(p.id)) {
                continue;
            }
            BigDecimal quantity = p.group.weighed()
                    ? BigDecimal.valueOf(300 + random.nextInt(1700)).movePointLeft(3)
                    : BigDecimal.valueOf(random.nextDouble() < 0.8 ? 1 : 2 + random.nextInt(3));
            BigDecimal left = available.getOrDefault(p.id, BigDecimal.ZERO);
            if (left.compareTo(quantity) < 0) {
                continue;
            }
            available.merge(p.id, quantity.negate(), BigDecimal::add);
            lines.put(p.id, new LinkedHashMap<>(Map.of("productId", p.id, "quantity", quantity.toPlainString(),
                    "clientUnitPrice", p.price.toPlainString())));
        }
        return new ArrayList<>(lines.values());
    }

    private Product pick() {
        double target = random.nextDouble() * weightSum;
        int index = java.util.Arrays.binarySearch(cumulative, target);
        return products.get(Math.min(products.size() - 1, index >= 0 ? index : -index - 1));
    }

    private void sell(String token, List<Map<String, Object>> lines, boolean card) {
        if (lines.isEmpty()) {
            return;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (var line : lines) {
            total = total.add(new BigDecimal((String) line.get("clientUnitPrice"))
                    .multiply(new BigDecimal((String) line.get("quantity"))).setScale(2, RoundingMode.HALF_UP));
        }
        Response response = postSale(token, lines, card, total);
        // Весовая строка из двух партий округляется по частям: как касса после пересчёта, берём итог сервера
        if (response.status() == 409 && response.code().equals("PRICE_CHANGED")
                && !response.body().path("params").path("total").isMissingNode()) {
            response = postSale(token, lines, card, new BigDecimal(response.body().path("params").path("total").asString()));
        }
        if (response.status() == 201) {
            sales.incrementAndGet();
        } else if (failedSales.incrementAndGet() <= 20) {
            log("чек отклонён: %d %s", response.status(), response.raw());
        }
    }

    private Response postSale(String token, List<Map<String, Object>> lines, boolean card, BigDecimal total) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("lines", lines);
        body.put("paymentMethod", card ? "CARD" : "CASH");
        body.put("clientTotal", total.toPlainString());
        if (!card) {
            body.put("cashReceived", total.divide(new BigDecimal("100"), 0, RoundingMode.UP).movePointRight(2)
                    .setScale(2, RoundingMode.HALF_UP).toPlainString());
        }
        return api.send("POST", "/api/v1/sales", token, body, key());
    }

    private void customerReturn(String token, LocalDate saleDate) {
        var rows = jdbc.queryForList("""
                select si.id, si.sale_id, si.quantity from sale_item si
                 where si.store_id = ? and si.sale_id in (select id from sale where store_id = ? and business_date = ?)
                 order by si.id limit 1 offset ?
                """, storeId, storeId, saleDate, random.nextInt(200));
        if (rows.isEmpty()) {
            return;
        }
        var row = rows.getFirst();
        Response response = api.send("POST", "/api/v1/returns", token, Map.of("saleId", row.get("sale_id"),
                "lines", List.of(Map.of("saleItemId", row.get("id"),
                        "quantity", ((BigDecimal) row.get("quantity")).toPlainString(),
                        "condition", random.nextBoolean() ? "SALEABLE" : "DAMAGED"))), key());
        if (response.status() != 201) {
            log("возврат отклонён: %d %s", response.status(), response.raw());
        }
    }

    private void writeOffExpired(String token) {
        Response preview = api.post("/api/v1/write-offs/bulk-expired/preview", token, Map.of());
        ok(preview, 200, "просмотр списания просрочки");
        int count = preview.body().path("batchCount").asInt(preview.body().path("batches").size());
        if (count == 0) {
            return;
        }
        Response posted = api.send("POST", "/api/v1/write-offs/bulk-expired", token,
                Map.of("expectedBatchCount", count), key());
        ok(posted, 201, "списание просрочки");
    }

    private void monthly(String token, LocalDate date, Map<String, Long> categories, boolean changePrices) {
        expense(token, date, categories.get("Аренда"), "45000.00", "TRANSFER");
        expense(token, date, categories.get("Зарплата"), "56000.00", "CASH");
        expense(token, date, categories.get("Коммунальные услуги"), (7000 + random.nextInt(5000)) + ".00", "TRANSFER");
        expense(token, date, categories.get("Связь и интернет"), "1200.00", "CARD");
        if (!changePrices) {
            return;
        }
        // Инфляция: каждый месяц 3% товаров дорожают на 3–8% (история цен, FR-029)
        for (Product p : products) {
            if (random.nextDouble() >= 0.03) {
                continue;
            }
            BigDecimal price = p.price.multiply(BigDecimal.valueOf(1.03 + random.nextDouble() * 0.05))
                    .setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", p.name);
            body.put("unit", p.group.weighed() ? "KG" : "PCS");
            body.put("retailPrice", price.toPlainString());
            body.put("trackExpiry", p.group.shelfLifeDays() > 0);
            if (p.group.shelfLifeDays() > 0) {
                body.put("shelfLifeDays", p.group.shelfLifeDays());
            }
            body.put("categoryId", p.categoryId);
            body.put("version", p.version);
            Response response = api.put("/api/v1/products/" + p.id, token, body);
            ok(response, 200, "цена " + p.name);
            p.version = response.body().path("version").asLong();
            p.price = price;
        }
    }

    private void expense(String token, LocalDate date, long category, String amount, String method) {
        ok(api.post("/api/v1/expenses", token, Map.of("expenseDate", date.toString(), "categoryId", category,
                "amount", amount, "paymentMethod", method)), 201, "расход");
    }

    // ---------- вспомогательное ----------

    private void setClock(LocalDate date, LocalTime time) {
        Instant target = date.atTime(time).atZone(BISHKEK).toInstant();
        clock.reset();
        clock.advance(Duration.between(Instant.now(), target));
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private static void ok(Response response, int status, String what) {
        if (response.status() != status) {
            throw new IllegalStateException(what + ": " + response.status() + " " + response.raw());
        }
    }

    private static String ean13(String twelve) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (twelve.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return twelve + (10 - sum % 10) % 10;
    }

    private static void log(String format, Object... args) {
        System.out.println("demo: " + String.format(format, args));
    }
}
