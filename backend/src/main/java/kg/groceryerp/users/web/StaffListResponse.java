package kg.groceryerp.users.web;

import java.util.List;
import kg.groceryerp.users.application.StaffList;

/**
 * Список сотрудников без пагинации: в магазине не больше 10 активных учётных записей (FR-016),
 * поэтому список всегда короткий. {@code activeCount}/{@code activeLimit} — счётчик «4 из 10» (P21).
 */
public record StaffListResponse(List<StaffView> items, long activeCount, int activeLimit) {

    static StaffListResponse of(StaffList list) {
        return new StaffListResponse(list.items().stream().map(StaffView::of).toList(), list.activeCount(),
                list.activeLimit());
    }
}
