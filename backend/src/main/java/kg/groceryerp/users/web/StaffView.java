package kg.groceryerp.users.web;

import java.time.Instant;
import java.util.List;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.users.application.StaffMember;

/** Сотрудник для OWNER (P21). Время — UTC ISO 8601, интерфейс показывает его по Бишкеку (AC-STORE-09). */
public record StaffView(long id, String fullName, String login, Role role, boolean active,
                        List<Permission> permissions, Instant lastLoginAt, boolean mustChangePassword,
                        Instant createdAt) {

    static StaffView of(StaffMember member) {
        return new StaffView(member.id(), member.fullName(), member.login(), member.role(), member.active(),
                member.permissions().stream().sorted().toList(), member.lastLoginAt(), member.mustChangePassword(),
                member.createdAt());
    }
}
