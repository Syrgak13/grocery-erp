package kg.groceryerp.returns.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import kg.groceryerp.returns.application.ReturnService;
import kg.groceryerp.returns.domain.CustomerReturn;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.web.PageResponse;
import org.springframework.format.annotation.DateTimeFormat;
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

/**
 * Возвраты покупателей (API.md §5.8). Оформлять может любой сотрудник: STAFF — по чекам текущего дня (BR-095),
 * OWNER — в окне возврата (BR-092). Обе проверки — на сервере при проведении.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Возвраты")
class ReturnController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private final ReturnService returns;

    ReturnController(ReturnService returns) {
        this.returns = returns;
    }

    @GetMapping("/sales/{id}/returnable")
    @Authenticated
    @Operation(summary = "Что можно вернуть по чеку: проданное, возвращённое, окно, истёкшие партии (FR-111, FR-117)")
    ReturnableView returnable(CurrentUser user, @PathVariable long id) {
        return ReturnableView.of(returns.returnable(user, id));
    }

    @GetMapping("/sales/returnable")
    @Authenticated
    @Operation(summary = "Поиск чека для возврата по номеру (FR-111)")
    ReturnableView returnableByNumber(CurrentUser user, @RequestParam(required = false) Long number) {
        return ReturnableView.of(returns.returnableByNumber(user, number));
    }

    @PostMapping("/returns")
    @Authenticated
    @Operation(summary = "Провести возврат: приход в исходные партии, брак — сразу в списание; заголовок Idempotency-Key"
            + " (FR-111–FR-117)")
    ResponseEntity<ReturnView> post(CurrentUser user, @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key,
                                    @RequestBody ReturnRequest request) {
        var outcome = returns.post(user, IdempotencyService.parseKey(key), request == null ? null : request.input());
        var builder = ResponseEntity.status(HttpStatus.CREATED);
        if (outcome.replayed()) {
            builder.header(REPLAYED, "true");
        }
        return builder.body(view(user, outcome.doc()));
    }

    @GetMapping("/returns")
    @Authenticated
    @Operation(summary = "История возвратов: STAFF — свои за сегодня, OWNER — все с фильтрами")
    PageResponse<ReturnListItem> list(CurrentUser user,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                      @RequestParam(required = false) Long saleId,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
        var result = returns.list(user, from, to, saleId, page, size);
        Set<Long> userIds = new HashSet<>();
        result.forEach(r -> userIds.add(r.getPostedBy()));
        var names = returns.userNames(user, userIds);
        var saleNumbers = returns.saleNumbers(user, result.getContent());
        return new PageResponse<>(result.getContent().stream()
                .map(r -> ReturnListItem.of(r, user.isOwner(), saleNumbers.get(r.getSaleId()), names.get(r.getPostedBy())))
                .toList(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/returns/{id}")
    @Authenticated
    @Operation(summary = "Возврат со строками и партиями; STAFF — только свой за сегодня")
    ReturnView get(CurrentUser user, @PathVariable long id) {
        return view(user, returns.get(user, id));
    }

    private ReturnView view(CurrentUser user, CustomerReturn doc) {
        return ReturnView.of(doc, user.isOwner(), returns.details(user, doc));
    }
}
