package kg.groceryerp.reporting.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditTrail;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.users.api.UserAccounts;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Журнал аудита для OWNER (API.md §5.12, FR-212): новые сверху, фильтры по дням Asia/Bishkek включительно,
 * сотруднику и типу события, курсорная пагинация. STAFF получает 403 (AC-AUD-03).
 */
@RestController
@RequestMapping("/api/v1/audit-log")
@Tag(name = "Отчёты")
class AuditLogController {

    @Schema(name = "AuditLogEntry")
    record Entry(long id, Instant createdAt, Long userId, String userName, String eventType, String entityType,
                 Long entityId, Map<String, Object> oldValue, Map<String, Object> newValue) {
    }

    @Schema(name = "AuditLogPage")
    record Page(List<Entry> items, String nextCursor) {
    }

    private final AuditTrail trail;
    private final UserAccounts users;

    AuditLogController(AuditTrail trail, UserAccounts users) {
        this.trail = trail;
        this.users = users;
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Журнал аудита магазина с фильтрами и курсором (FR-212)")
    Page list(CurrentUser user,
              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
              @RequestParam(required = false) Long userId,
              @RequestParam(required = false) String eventType,
              @RequestParam(required = false) String cursor,
              @RequestParam(defaultValue = "" + AuditTrail.DEFAULT_SIZE) int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "from");
        }
        String type = eventType == null || eventType.isBlank() ? null : eventType.strip();
        if (type != null && !AuditEventTypes.ALL.contains(type)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "eventType");
        }
        var filter = new AuditTrail.Filter(startOf(from), to == null ? null : startOf(to.plusDays(1)), userId, type);
        AuditTrail.Page page = trail.page(user.storeId(), filter, cursor, size);
        var ids = new HashSet<Long>();
        page.items().stream().map(AuditTrail.Entry::userId).filter(Objects::nonNull).forEach(ids::add);
        Map<Long, String> names = users.fullNames(user.storeId(), ids);
        return new Page(page.items().stream()
                .map(e -> new Entry(e.id(), e.createdAt(), e.userId(), e.userId() == null ? null : names.get(e.userId()),
                        e.eventType(), e.entityType(), e.entityId(), e.oldValue(), e.newValue()))
                .toList(), page.nextCursor());
    }

    private static Instant startOf(LocalDate day) {
        return day == null ? null : day.atStartOfDay(BusinessClock.BUSINESS_ZONE).toInstant();
    }
}
