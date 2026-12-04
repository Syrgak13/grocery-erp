package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.application.BatchControlService;
import kg.groceryerp.inventory.application.ReconciliationService;
import kg.groceryerp.inventory.application.StockReadService;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Склад: партии, движения, блокировка партии, стоимость склада и сверка (API.md §5.6). Количество партии
 * меняется лишь движениями документов, маршрута для прямого изменения нет (FR-066, AC-BATCH-05).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Склад")
class InventoryController {

    private final StockReadService stock;
    private final ProductCatalog catalog;
    private final BatchControlService control;
    private final ReconciliationService reconciliation;
    private final BusinessClock clock;

    InventoryController(StockReadService stock, ProductCatalog catalog, BatchControlService control,
                        ReconciliationService reconciliation, BusinessClock clock) {
        this.stock = stock;
        this.catalog = catalog;
        this.control = control;
        this.reconciliation = reconciliation;
        this.clock = clock;
    }

    @PostMapping("/batches/{id}/block")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Заблокировать партию: не продаётся и не входит в «доступно» (FR-063)")
    BatchView block(CurrentUser user, @PathVariable long id, @RequestBody(required = false) BlockBatchRequest request) {
        return BatchView.of(control.block(user, id, request == null ? null : request.reason()), true, stock.today());
    }

    @PostMapping("/batches/{id}/unblock")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Снять блокировку партии")
    BatchView unblock(CurrentUser user, @PathVariable long id) {
        return BatchView.of(control.unblock(user, id), true, stock.today());
    }

    @PutMapping("/batches/{id}/markdown")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Уценить партию: цена ниже розничной, применяется на кассе автоматически (FR-064, FR-105)")
    BatchView markDown(CurrentUser user, @PathVariable long id, @RequestBody MarkdownRequest request) {
        return BatchView.of(control.markDown(user, id, request == null ? null : request.price()), true, stock.today());
    }

    @DeleteMapping("/batches/{id}/markdown")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Снять уценку партии")
    BatchView clearMarkdown(CurrentUser user, @PathVariable long id) {
        return BatchView.of(control.clearMarkdown(user, id), true, stock.today());
    }

    @GetMapping("/stock/value")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Стоимость склада по средней себестоимости (FR-076)")
    StockValueView value(CurrentUser user) {
        var value = control.stockValue(user);
        return new StockValueView(value.totalValue().toPlainString(), value.productCount(),
                value.totalQty().toPlainString(), clock.now());
    }

    @PostMapping("/stock/reconciliation")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Запустить сверку остатков сейчас; данные не исправляются (FR-075)")
    ReconciliationView reconcile(CurrentUser user) {
        return reconciliationView(user, reconciliation.runManually(user));
    }

    @GetMapping("/stock/reconciliation/latest")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Последний результат сверки; 204, если сверка ещё не выполнялась")
    ResponseEntity<ReconciliationView> latestReconciliation(CurrentUser user) {
        return reconciliation.latest(user).map(run -> ResponseEntity.ok(reconciliationView(user, run)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private ReconciliationView reconciliationView(CurrentUser user, ReconciliationService.Run run) {
        var productIds = run.issues().stream().map(ReconciliationService.Issue::productId).distinct().toList();
        var batchIds = run.issues().stream().map(ReconciliationService.Issue::batchId).filter(java.util.Objects::nonNull)
                .distinct().toList();
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(), productIds);
        Map<Long, Batch> batches = stock.batchesById(user.storeId(), batchIds);
        var issues = run.issues().stream().map(i -> new ReconciliationView.Issue(i.kind().name(), i.productId(),
                products.containsKey(i.productId()) ? products.get(i.productId()).name() : null, i.batchId(),
                i.batchId() != null && batches.containsKey(i.batchId()) ? batches.get(i.batchId()).getNumber() : null,
                i.expected().setScale(3).toPlainString(), i.actual().setScale(3).toPlainString(),
                i.actual().subtract(i.expected()).setScale(3).toPlainString())).toList();
        return new ReconciliationView(run.id(), run.trigger().name(), run.startedAt(), run.finishedAt(), run.issueCount(),
                issues);
    }

    @GetMapping("/products/{id}/batches")
    @Authenticated
    @Operation(summary = "Партии товара по сроку; all=true — включая израсходованные (FR-062, AC-BATCH-02)")
    List<BatchView> batches(CurrentUser user, @PathVariable long id, @RequestParam(defaultValue = "false") boolean all) {
        if (catalog.snapshots(user.storeId(), List.of(id)).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        LocalDate today = stock.today();
        return stock.batchesOf(user, id, all).stream().map(b -> BatchView.of(b, user.isOwner(), today)).toList();
    }

    @GetMapping("/batches/{id}")
    @Authenticated
    @Operation(summary = "Партия")
    BatchView batch(CurrentUser user, @PathVariable long id) {
        return BatchView.of(stock.batch(user, id), user.isOwner(), stock.today());
    }

    @GetMapping("/movements")
    @Authenticated
    @Operation(summary = "Журнал движений, новые сверху; STAFF — без стоимостей (FR-071, FR-074)")
    PageResponse<MovementView> movements(CurrentUser user, @RequestParam(required = false) Long productId,
                                         @RequestParam(required = false) Long batchId,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "50") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var result = stock.movements(user, productId, batchId, page, size);
        var productIds = result.getContent().stream().map(m -> m.getProductId()).distinct().toList();
        var batchIds = result.getContent().stream().map(m -> m.getBatchId()).distinct().toList();
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(), productIds);
        Map<Long, Batch> batches = stock.batchesById(user.storeId(), batchIds);
        var items = result.getContent().stream()
                .map(m -> MovementView.of(m, user.isOwner(),
                        products.containsKey(m.getProductId()) ? products.get(m.getProductId()).name() : null,
                        batches.containsKey(m.getBatchId()) ? batches.get(m.getBatchId()).getNumber() : null))
                .toList();
        return new PageResponse<>(items, page, size, result.getTotalElements(), result.getTotalPages());
    }
}
