package kg.groceryerp.expiration.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expiration.application.ExpiryService;
import kg.groceryerp.expiration.domain.RiskLevel;
import kg.groceryerp.expiration.domain.ActionMark;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Сроки годности, риск и центр действий (API.md §5.9). Списки и риск видят обе роли, STAFF — без денег
 * (FR-146); сумма под риском, «сохранено» и пересчёт — только OWNER.
 */
@RestController
@RequestMapping("/api/v1/expiry")
@Tag(name = "Сроки годности")
class ExpiryController {

    private final ExpiryService expiry;

    ExpiryController(ExpiryService expiry) {
        this.expiry = expiry;
    }

    @GetMapping("/batches")
    @Authenticated
    @Operation(summary = "Списки сроков: истёкшие, истекают сегодня, до порогов T1, T2, T3 (FR-141, FR-146)")
    ExpiryViews.Lists batches(CurrentUser user) {
        var assessment = expiry.assess(user);
        List<ExpiryViews.Group> groups = new ArrayList<>();
        ExpiryService.groups(assessment).forEach((group, items) -> groups.add(new ExpiryViews.Group(group,
                items.stream().map(i -> RiskBatchView.of(i, user.isOwner())).toList())));
        return new ExpiryViews.Lists(assessment.today(), ExpiryViews.Thresholds.of(assessment.rules()), groups);
    }

    @GetMapping("/risk")
    @Authenticated
    @Operation(summary = "Оценка риска партий с объяснением; фильтры level и categoryId (0 — без категории)"
            + " (FR-181–FR-185)")
    ExpiryViews.Risk risk(CurrentUser user, @RequestParam(required = false) RiskLevel level,
                          @RequestParam(required = false) Long categoryId) {
        var assessment = expiry.risk(user, level, categoryId);
        return new ExpiryViews.Risk(assessment.today(), ExpiryViews.Thresholds.of(assessment.rules()),
                assessment.items().stream().map(i -> RiskBatchView.of(i, user.isOwner())).toList());
    }

    @GetMapping("/risk/summary")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Сумма под риском по уровням, число истёкших партий — для панели (FR-172)")
    ExpiryViews.Summary summary(CurrentUser user) {
        return ExpiryViews.Summary.of(expiry.summary(user));
    }

    @GetMapping("/actions")
    @Authenticated
    @Operation(summary = "Центр действий: рекомендации по партиям и выполненные отметки (FR-142); STAFF —"
            + " «выложить вперёд», списание — с правом stock.writeoff")
    ExpiryViews.Actions actions(CurrentUser user) {
        var items = expiry.actions(user);
        List<ActionMark> marks = items.stream().flatMap(i -> i.done().stream()).toList();
        Map<Long, String> names = expiry.userNames(user, marks);
        return new ExpiryViews.Actions(expiry.today(), items.stream()
                .map(i -> new ExpiryViews.ActionItem(RiskBatchView.of(i.item(), user.isOwner(), i.available()),
                        i.available(), i.done().stream().map(m -> ExpiryViews.Done.of(m, names)).toList()))
                .toList());
    }

    @PostMapping("/actions")
    @Authenticated
    @Operation(summary = "Отметить действие выполненным: 201 — новая отметка, 200 — уже была (FR-143). Уценка и"
            + " возврат поставщику — OWNER, списание — с правом stock.writeoff")
    ResponseEntity<ExpiryViews.Done> mark(CurrentUser user, @RequestBody(required = false) ExpiryActionRequest request) {
        var marked = expiry.mark(user, request == null ? null : request.input());
        var done = ExpiryViews.Done.of(marked.mark(), expiry.userNames(user, List.of(marked.mark())));
        return ResponseEntity.status(marked.created() ? HttpStatus.CREATED : HttpStatus.OK).body(done);
    }

    @GetMapping("/saved")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "«Сохранено от просрочки» за период — оценка с формулой (FR-186, BR-167)")
    ExpiryViews.Saved saved(CurrentUser user,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ExpiryViews.Saved.of(expiry.saved(user, from, to));
    }

    @PostMapping("/recalculate")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Пересчитать сейчас и записать переходы в CRITICAL/HIGH; не чаще раза в минуту (FR-144)")
    ExpiryViews.Recalculated recalculate(CurrentUser user) {
        var result = expiry.recalculate(user);
        return new ExpiryViews.Recalculated(result.at(), result.newEvents());
    }
}
