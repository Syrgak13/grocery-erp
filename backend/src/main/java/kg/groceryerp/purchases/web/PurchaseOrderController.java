package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.purchases.application.PurchaseOrderService;
import kg.groceryerp.purchases.domain.PurchaseOrder;
import kg.groceryerp.purchases.domain.PurchaseOrderStatus;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.RequiresPermission;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Заказы поставщику (API.md §5.5, FR-057–FR-059). Заказы ведёт OWNER; ожидаемые поставки и строки для приёмки по
 * заказу доступны и STAFF с правом приёмки (без цен, D-063).
 */
@RestController
@RequestMapping("/api/v1/purchase-orders")
@Tag(name = "Заказы поставщику")
class PurchaseOrderController {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final PurchaseOrderService orders;
    private final JsonMapper json;

    PurchaseOrderController(PurchaseOrderService orders, JsonMapper json) {
        this.orders = orders;
        this.json = json;
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Заказы, новые сверху; фильтры status и supplierId (FR-057)")
    PageResponse<PurchaseOrderViews.ListItem> list(CurrentUser user,
                                                   @RequestParam(required = false) PurchaseOrderStatus status,
                                                   @RequestParam(required = false) Long supplierId,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var result = orders.list(user, status, supplierId, page, size);
        var names = orders.supplierNames(user,
                result.getContent().stream().map(PurchaseOrder::getSupplierId).distinct().toList());
        LocalDate today = orders.today();
        var items = result.getContent().stream()
                .map(o -> PurchaseOrderViews.listItem(o, names.get(o.getSupplierId()), today)).toList();
        return new PageResponse<>(items, page, size, result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Создать черновик заказа (FR-057)")
    ResponseEntity<PurchaseOrderViews.Order> create(CurrentUser user, @RequestBody PurchaseOrderRequests.Draft request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(view(user, orders.create(user, request.draft())));
    }

    @GetMapping("/expected")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Ожидаемые поставки с отметкой просроченных (FR-059, BR-152)")
    PurchaseOrderViews.ExpectedList expected(CurrentUser user) {
        var list = orders.expected(user);
        var all = list.stream().map(PurchaseOrderService.Expected::order).toList();
        Map<Long, ProductSnapshot> products = orders.products(user, all);
        var names = orders.supplierNames(user, all.stream().map(PurchaseOrder::getSupplierId).distinct().toList());
        var items = list.stream().map(e -> {
            PurchaseOrder o = e.order();
            var lines = o.getItems().stream().filter(i -> i.remaining().signum() > 0).map(i -> {
                ProductSnapshot p = products.get(i.getProductId());
                return new PurchaseOrderViews.ExpectedLine(i.getProductId(), p == null ? null : p.name(),
                        p == null ? null : p.unit(), PurchaseOrderViews.qty(i.remaining()));
            }).toList();
            return new PurchaseOrderViews.Expected(o.getId(), o.getNumber(), o.getStatus().name(),
                    new PurchaseOrderViews.Supplier(o.getSupplierId(), names.get(o.getSupplierId())),
                    o.getExpectedDate(), e.overdueDays(), e.ignored(), lines);
        }).toList();
        return new PurchaseOrderViews.ExpectedList(orders.today(), items);
    }

    @GetMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Заказ со строками: заказано, принято, отменено, ожидается")
    PurchaseOrderViews.Order get(CurrentUser user, @PathVariable long id) {
        return view(user, orders.get(user, id));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить черновик; не DRAFT — 409 DOCUMENT_NOT_DRAFT")
    PurchaseOrderViews.Order update(CurrentUser user, @PathVariable long id,
                                    @RequestBody PurchaseOrderRequests.Draft request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        return view(user, orders.update(user, id, request.draft(), request.version()));
    }

    @PostMapping("/{id}/order")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "DRAFT → ORDERED; expectedDate обязательна (FR-057)")
    PurchaseOrderViews.Order order(CurrentUser user, @PathVariable long id,
                                   @RequestBody(required = false) PurchaseOrderRequests.ExpectedDate request) {
        return view(user, orders.order(user, id, request == null ? null : request.expectedDate()));
    }

    @PostMapping("/{id}/reschedule")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Новая ожидаемая дата открытого заказа (BR-152)")
    PurchaseOrderViews.Order reschedule(CurrentUser user, @PathVariable long id,
                                        @RequestBody(required = false) PurchaseOrderRequests.ExpectedDate request) {
        return view(user, orders.reschedule(user, id, request == null ? null : request.expectedDate()));
    }

    @PostMapping("/{id}/cancel")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отменить черновик или непринятый остаток (BR-153)")
    PurchaseOrderViews.Order cancel(CurrentUser user, @PathVariable long id) {
        return view(user, orders.cancel(user, id));
    }

    @GetMapping("/{id}/receipt-lines")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Строки для приёмки по открытому заказу (FR-058); последняя цена — только OWNER")
    PurchaseOrderViews.ReceiptTemplate receiptLines(CurrentUser user, @PathVariable long id) {
        var template = orders.receiptTemplate(user, id);
        PurchaseOrder o = template.order();
        String supplier = orders.supplierNames(user, List.of(o.getSupplierId())).get(o.getSupplierId());
        var lines = template.lines().stream().map(l -> new PurchaseOrderViews.ReceiptLine(l.product().id(),
                l.product().name(), l.product().unit(), l.product().trackExpiry(), PurchaseOrderViews.qty(l.quantity()),
                user.isOwner() && l.lastPrice() != null ? l.lastPrice().setScale(4).toPlainString() : null)).toList();
        return new PurchaseOrderViews.ReceiptTemplate(o.getId(), o.getNumber(),
                new PurchaseOrderViews.Supplier(o.getSupplierId(), supplier), lines);
    }

    private PurchaseOrderViews.Order view(CurrentUser user, PurchaseOrder o) {
        Map<Long, ProductSnapshot> products = orders.products(user, List.of(o));
        String supplier = orders.supplierNames(user, List.of(o.getSupplierId())).get(o.getSupplierId());
        var lines = o.getItems().stream()
                .map(i -> PurchaseOrderViews.line(i, products.get(i.getProductId()), explanation(i.getExplanation())))
                .toList();
        return new PurchaseOrderViews.Order(o.getId(), o.getNumber(), o.getStatus().name(),
                new PurchaseOrderViews.Supplier(o.getSupplierId(), supplier), o.getExpectedDate(),
                o.overdueDays(orders.today()), o.getComment(), lines, o.getCreatedAt(), o.getOrderedAt(),
                o.getClosedAt(), o.getVersion());
    }

    private Map<String, Object> explanation(String text) {
        if (text == null) {
            return null;
        }
        return new HashMap<>(json.readValue(text, MAP));
    }
}
