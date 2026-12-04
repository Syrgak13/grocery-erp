package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kg.groceryerp.inventory.application.WriteOffService;
import kg.groceryerp.shared.idempotency.IdempotencyService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Списания (API.md §5.6): проведение сразу, с ключом идемпотентности; STAFF — без стоимости. */
@RestController
@RequestMapping("/api/v1/write-offs")
@Tag(name = "Склад")
class WriteOffController {

    private final WriteOffService writeOffs;

    WriteOffController(WriteOffService writeOffs) {
        this.writeOffs = writeOffs;
    }

    @GetMapping
    @RequiresPermission(Permission.STOCK_WRITEOFF)
    @Operation(summary = "Списания, новые сверху; STAFF — без стоимости (FR-127)")
    PageResponse<WriteOffListItem> list(CurrentUser user, @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        Paging.check(page, size);
        var result = writeOffs.list(user, page, size);
        return new PageResponse<>(result.getContent().stream().map(w -> WriteOffListItem.of(w, user.isOwner())).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.STOCK_WRITEOFF)
    @Operation(summary = "Списание со строками")
    WriteOffView get(CurrentUser user, @PathVariable long id) {
        var doc = writeOffs.get(user, id);
        return WriteOffView.of(doc, user.isOwner(), writeOffs.batchNumbers(user, doc));
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_WRITEOFF)
    @Operation(summary = "Провести списание: движения WRITE_OFF, стоимость по средней; заголовок Idempotency-Key (FR-121, FR-122)")
    ResponseEntity<WriteOffView> post(CurrentUser user, @RequestHeader(name = Paging.IDEMPOTENCY_KEY, required = false) String key,
                                      @RequestBody WriteOffRequest request) {
        return respond(user, writeOffs.post(user, IdempotencyService.parseKey(key), request.input()), HttpStatus.CREATED);
    }

    @PostMapping("/bulk-expired/preview")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Истёкшие партии с остатком и сумма списания (BR-106)")
    ExpiredPreviewView previewExpired(CurrentUser user) {
        return ExpiredPreviewView.of(writeOffs.previewExpired(user));
    }

    @PostMapping("/bulk-expired")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Списать все истёкшие одним документом; набор изменился — 409 BATCH_SET_CHANGED (FR-123)")
    ResponseEntity<WriteOffView> postExpired(CurrentUser user,
                                             @RequestHeader(name = Paging.IDEMPOTENCY_KEY, required = false) String key,
                                             @RequestBody BulkExpiredRequest request) {
        return respond(user, writeOffs.postExpired(user, IdempotencyService.parseKey(key), request.expectedBatchCount()),
                HttpStatus.CREATED);
    }

    @PostMapping("/{id}/reverse")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отменить списание сторно: количество возвращается в те же партии (FR-125, BR-104)")
    ResponseEntity<WriteOffView> reverse(CurrentUser user, @PathVariable long id,
                                         @RequestHeader(name = Paging.IDEMPOTENCY_KEY, required = false) String key) {
        return respond(user, writeOffs.reverse(user, id, IdempotencyService.parseKey(key)), HttpStatus.CREATED);
    }

    private ResponseEntity<WriteOffView> respond(CurrentUser user, WriteOffService.Outcome outcome, HttpStatus status) {
        // Повтор с тем же ключом получает тот же ответ, что и первый запрос, плюс признак повтора (BR-051)
        var builder = ResponseEntity.status(status);
        if (outcome.replayed()) {
            builder.header(Paging.REPLAYED, "true");
        }
        var doc = outcome.writeOff();
        return builder.body(WriteOffView.of(doc, user.isOwner(), writeOffs.batchNumbers(user, doc)));
    }
}
