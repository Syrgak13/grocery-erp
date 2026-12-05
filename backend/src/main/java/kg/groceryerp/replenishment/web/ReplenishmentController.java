package kg.groceryerp.replenishment.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.replenishment.application.ProductReplenishmentService;
import kg.groceryerp.replenishment.application.ReplenishmentService;
import kg.groceryerp.replenishment.application.ReplenishmentService.Recommendation;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Объяснимое пополнение (API.md §5.10, FR-191–FR-198) и параметры пополнения товара (FR-028, FR-044). Только OWNER. */
@RestController
@Tag(name = "Пополнение")
class ReplenishmentController {

    private final ReplenishmentService replenishment;
    private final ProductReplenishmentService products;

    ReplenishmentController(ReplenishmentService replenishment, ProductReplenishmentService products) {
        this.replenishment = replenishment;
        this.products = products;
    }

    @GetMapping("/api/v1/replenishment/recommendations")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Рекомендации по поставщикам, срочные сверху (FR-191, FR-193); supplierId=0 — «Без поставщика»")
    ReplenishmentViews.Recommendations recommendations(CurrentUser user,
                                                        @RequestParam(required = false) Long supplierId,
                                                        @RequestParam(defaultValue = "false") boolean urgentOnly,
                                                        @RequestParam(required = false) Long categoryId) {
        var plan = replenishment.recommendations(user, supplierId, urgentOnly, categoryId);
        Map<Long, List<Recommendation>> bySupplier = new LinkedHashMap<>();
        plan.items().forEach(r -> bySupplier.computeIfAbsent(ReplenishmentService.supplierKey(r),
                k -> new ArrayList<>()).add(r));
        List<ReplenishmentViews.Group> groups = new ArrayList<>();
        bySupplier.forEach((key, items) -> {
            Recommendation first = items.getFirst();
            groups.add(new ReplenishmentViews.Group(first.supplier() == null ? null
                    : new ReplenishmentViews.Supplier(first.supplier().id(), first.supplier().name()),
                    items.stream().map(ReplenishmentViews.Item::of).toList()));
        });
        // Поставщики по названию, «Без поставщика» последней группой
        groups.sort(Comparator.comparing((ReplenishmentViews.Group g) -> g.supplier() == null)
                .thenComparing(g -> g.supplier() == null ? "" : g.supplier().name().toLowerCase()));
        int urgent = (int) plan.items().stream().filter(r -> r.result().urgent()).count();
        return new ReplenishmentViews.Recommendations(plan.today(), plan.items().size(), urgent, groups);
    }

    @GetMapping("/api/v1/replenishment/recommendations/{productId}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Рекомендация товара с полным объяснением (FR-192), в том числе «заказ не нужен»")
    ReplenishmentViews.Item recommendation(CurrentUser user, @PathVariable long productId) {
        return ReplenishmentViews.Item.of(replenishment.recommendation(user, productId));
    }

    @GetMapping("/api/v1/replenishment/summary")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Для панели: рекомендации, срочные, поставки на сегодня, просроченные заказы (FR-172)")
    ReplenishmentViews.Summary summary(CurrentUser user) {
        var s = replenishment.summary(user);
        return new ReplenishmentViews.Summary(s.today(), s.recommendations(), s.urgent(), s.expectedToday(),
                s.overdueOrders());
    }

    @PostMapping("/api/v1/replenishment/orders")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Черновик заказа из выбранных рекомендаций (FR-194, FR-195); автоматических заказов нет (BR-178)")
    ResponseEntity<ReplenishmentViews.OrderCreated> order(CurrentUser user,
                                                          @RequestBody ReplenishmentRequests.Order request) {
        long id = replenishment.createOrder(user, request.supplierId(), request.expectedDate(), request.input());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ReplenishmentViews.OrderCreated(id));
    }

    @GetMapping("/api/v1/products/{id}/replenishment")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Параметры пополнения товара и его поставщики (FR-028, FR-044)")
    ReplenishmentViews.Settings settings(CurrentUser user, @PathVariable long id) {
        return view(user, products.get(user, id));
    }

    @PutMapping("/api/v1/products/{id}/replenishment")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить параметры пополнения и свой срок поставки у поставщиков (FR-028, BR-131)")
    ReplenishmentViews.Settings update(CurrentUser user, @PathVariable long id,
                                       @RequestBody ReplenishmentRequests.Settings request) {
        return view(user, products.update(user, id, request.update()));
    }

    private ReplenishmentViews.Settings view(CurrentUser user, ProductReplenishmentService.Settings s) {
        var p = s.product();
        var terms = new LinkedHashMap<Long, kg.groceryerp.suppliers.api.SupplierDirectory.SupplierTerms>();
        replenishment.supplierTerms(user.storeId()).forEach(t -> terms.put(t.id(), t));
        List<ReplenishmentViews.SupplierLink> links = new ArrayList<>();
        for (var link : s.links()) {
            var t = terms.get(link.supplierId());
            links.add(new ReplenishmentViews.SupplierLink(link.supplierId(), t == null ? null : t.name(),
                    t != null && t.active(), link.leadTimeDays(), t == null ? null : t.leadTimeDays(),
                    link.lastPurchasePrice() == null ? null : link.lastPurchasePrice().setScale(4).toPlainString(),
                    link.lastPurchaseAt()));
        }
        var d = s.defaults();
        return new ReplenishmentViews.Settings(p.id(), p.unit(), p.trackExpiry(), p.shelfLifeDays(),
                p.preferredSupplierId(), p.safetyDays(),
                p.orderMultiple() == null ? null : p.orderMultiple().setScale(3).toPlainString(),
                p.minOrderQty() == null ? null : p.minOrderQty().setScale(3).toPlainString(),
                new ReplenishmentViews.Defaults(d.leadTimeDays(), d.orderCycleDays(), d.safetyDays()), links);
    }
}
