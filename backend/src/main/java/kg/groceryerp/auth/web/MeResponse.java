package kg.groceryerp.auth.web;

import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.Role;

/**
 * Профиль вошедшего (API.md §5.1). {@code businessDate} — «сегодня» магазина по Бишкеку (D-045 п. 6),
 * чтобы клиент не зависел от часов устройства. Права — для показа разделов; защита — на сервере (FR-010).
 */
public record MeResponse(long id, String login, String fullName, Role role, List<Permission> permissions,
                         boolean mustChangePassword, StoreRef store, LocalDate businessDate) {

    public record StoreRef(long id, String name, String currency, String timeZone) {
    }
}
