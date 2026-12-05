package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Objects;
import kg.groceryerp.purchases.domain.PaymentStatus;
import kg.groceryerp.purchases.application.PurchaseService;
import kg.groceryerp.purchases.domain.Purchase;
import kg.groceryerp.purchases.domain.PurchaseStatus;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.RequiresPermission;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Приёмка товара (API.md §5.5). STAFF с правом {@code purchase.receive} — только свои документы. */
@RestController
@RequestMapping("/api/v1/purchases")
@Tag(name = "Закупки")
class PurchaseController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private final PurchaseService purchases;

    PurchaseController(PurchaseService purchases) {
        this.purchases = purchases;
    }

    @GetMapping
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Приёмки, новые сверху; STAFF — только свои (FR-056)")
    PageResponse<PurchaseListItem> list(CurrentUser user, @RequestParam(required = false) PurchaseStatus status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var result = purchases.list(user, status, page, size);
        var names = purchases.supplierNames(user,
                result.getContent().stream().map(Purchase::getSupplierId).filter(Objects::nonNull).distinct().toList());
        List<PurchaseListItem> items = result.getContent().stream()
                .map(p -> PurchaseListItem.of(p, p.getSupplierId() == null ? null : names.get(p.getSupplierId())))
                .toList();
        return new PageResponse<>(items, page, size, result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Создать черновик приёмки (FR-051)")
    ResponseEntity<PurchaseView> create(CurrentUser user, @RequestBody PurchaseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(view(user, purchases.create(user, request.draft())));
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Приёмка со строками")
    PurchaseView get(CurrentUser user, @PathVariable long id) {
        return view(user, purchases.get(user, id));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Изменить черновик; проведённый — 409 DOCUMENT_NOT_DRAFT (FR-053)")
    PurchaseView update(CurrentUser user, @PathVariable long id, @RequestBody PurchaseRequest request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        return view(user, purchases.update(user, id, request.draft(), request.version()));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Удалить черновик (FR-053)")
    ResponseEntity<Void> delete(CurrentUser user, @PathVariable long id) {
        purchases.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/post")
    @RequiresPermission(Permission.PURCHASE_RECEIVE)
    @Operation(summary = "Провести: партии, движения RECEIPT, средняя себестоимость; заголовок Idempotency-Key (FR-052)")
    ResponseEntity<PurchaseView> post(CurrentUser user, @PathVariable long id,
                                      @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key,
                                      @RequestBody(required = false) PostPurchaseRequest request) {
        PostPurchaseRequest flags = request == null ? new PostPurchaseRequest(false, false) : request;
        var outcome = purchases.post(user, id, IdempotencyService.parseKey(key), flags.zeroCost(), flags.suspiciousExpiry());
        return respond(user, outcome);
    }

    @PostMapping("/{id}/cancel")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отменить проведённую приёмку сторно, если партии не расходовались (FR-054)")
    ResponseEntity<PurchaseView> cancel(CurrentUser user, @PathVariable long id,
                                        @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key) {
        return respond(user, purchases.cancel(user, id, IdempotencyService.parseKey(key)));
    }

    private ResponseEntity<PurchaseView> respond(CurrentUser user, PurchaseService.Outcome outcome) {
        var builder = ResponseEntity.ok();
        if (outcome.replayed()) {
            builder.header(REPLAYED, "true");
        }
        return builder.body(view(user, outcome.purchase()));
    }

    private PurchaseView view(CurrentUser user, Purchase purchase) {
        String supplierName = purchase.getSupplierId() == null ? null
                : purchases.supplierNames(user, List.of(purchase.getSupplierId())).get(purchase.getSupplierId());
        return PurchaseView.of(purchase, supplierName, purchases.batchNumbers(user, purchase),
                purchases.orderNumber(user, purchase), user.isOwner());
    }

    /** {@code PATCH /purchases/{id}/payment-status}. */
    @Schema(name = "PaymentStatusRequest")
    record PaymentRequest(PaymentStatus status) {
    }

    @PatchMapping("/{id}/payment-status")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отметить приёмку оплаченной или неоплаченной (FR-046); только проведённую")
    PurchaseView payment(CurrentUser user, @PathVariable long id, @RequestBody PaymentRequest request) {
        purchases.changePayment(user, id, request == null ? null : request.status());
        return view(user, purchases.get(user, id));
    }
}
