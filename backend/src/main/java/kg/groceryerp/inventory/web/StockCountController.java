package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kg.groceryerp.inventory.application.StockCountService;
import kg.groceryerp.inventory.domain.StockCount;
import kg.groceryerp.inventory.domain.StockCountStatus;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.RequiresPermission;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Инвентаризация и быстрая корректировка (API.md §5.6). Право {@code stock.count}; STAFF — без сумм. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Склад")
class StockCountController {

    private final StockCountService counts;

    StockCountController(StockCountService counts) {
        this.counts = counts;
    }

    @GetMapping("/stock-counts")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Инвентаризации, новые сверху; quick=true — вместе с быстрыми корректировками")
    PageResponse<StockCountListItem> list(CurrentUser user, @RequestParam(required = false) StockCountStatus status,
                                          @RequestParam(defaultValue = "false") boolean quick,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        Paging.check(page, size);
        var result = counts.list(user, status, quick, page, size);
        return new PageResponse<>(result.getContent().stream().map(c -> StockCountListItem.of(c, user.isOwner())).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping("/stock-counts")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Создать инвентаризацию: все товары, категория или список (FR-081)")
    ResponseEntity<StockCountView> create(CurrentUser user, @RequestBody StockCountRequest request) {
        StockCount count = counts.create(user, request.scopeType(), request.categoryId(), request.productIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(view(user, count));
    }

    @GetMapping("/stock-counts/{id}")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Инвентаризация со строками: учёт сейчас и в момент ввода факта")
    StockCountView get(CurrentUser user, @PathVariable long id) {
        return view(user, counts.get(user, id));
    }

    @PutMapping("/stock-counts/{id}/lines")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Ввод фактических количеств пакетом (FR-082)")
    StockCountView enter(CurrentUser user, @PathVariable long id, @RequestBody StockCountLinesRequest request) {
        return view(user, counts.enter(user, id, request.entries()));
    }

    @PostMapping("/stock-counts/{id}/post")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Провести: недостача по FEFO, излишек — новая партия; учёт изменился — 409 COUNT_STALE (FR-082–FR-085)")
    ResponseEntity<StockCountView> post(CurrentUser user, @PathVariable long id,
                                        @RequestHeader(name = Paging.IDEMPOTENCY_KEY, required = false) String key,
                                        @RequestBody(required = false) PostStockCountRequest request) {
        boolean confirm = request != null && request.confirmed();
        return respond(user, counts.post(user, id, IdempotencyService.parseKey(key), confirm), HttpStatus.OK);
    }

    @DeleteMapping("/stock-counts/{id}")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Удалить черновик")
    ResponseEntity<Void> delete(CurrentUser user, @PathVariable long id) {
        counts.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/stock-adjustments")
    @RequiresPermission(Permission.STOCK_COUNT)
    @Operation(summary = "Быстрая корректировка одного товара: документ из одной строки (FR-086)")
    ResponseEntity<StockCountView> adjust(CurrentUser user,
                                          @RequestHeader(name = Paging.IDEMPOTENCY_KEY, required = false) String key,
                                          @RequestBody StockAdjustmentRequest request) {
        return respond(user, counts.adjust(user, IdempotencyService.parseKey(key), request.entry()), HttpStatus.CREATED);
    }

    private ResponseEntity<StockCountView> respond(CurrentUser user, StockCountService.Outcome outcome, HttpStatus status) {
        var builder = ResponseEntity.status(status);
        if (outcome.replayed()) {
            builder.header(Paging.REPLAYED, "true");
        }
        return builder.body(view(user, outcome.count()));
    }

    private StockCountView view(CurrentUser user, StockCount count) {
        return StockCountView.of(count, user.isOwner(), counts.bookQuantities(user, count));
    }
}
