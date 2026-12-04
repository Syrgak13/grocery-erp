package kg.groceryerp.users.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.users.application.StaffService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Сотрудники (API.md §5.2, FR-013–FR-018). Все маршруты — только OWNER. */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Сотрудники")
class StaffController {

    private final StaffService staff;

    StaffController(StaffService staff) {
        this.staff = staff;
    }

    @GetMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Сотрудники магазина с последним входом")
    StaffListResponse list(CurrentUser user) {
        return StaffListResponse.of(staff.list(user));
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Создать сотрудника (STAFF) с временным паролем")
    ResponseEntity<StaffView> create(CurrentUser user, @Valid @RequestBody CreateStaffRequest request) {
        StaffView created = StaffView.of(staff.create(user, request.fullName(), request.login(),
                request.temporaryPassword()));
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Карточка сотрудника")
    StaffView get(CurrentUser user, @PathVariable long id) {
        return StaffView.of(staff.get(user, id));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить имя сотрудника")
    StaffView rename(CurrentUser user, @PathVariable long id, @Valid @RequestBody RenameStaffRequest request) {
        return StaffView.of(staff.rename(user, id, request.fullName()));
    }

    @PostMapping("/{id}/deactivate")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Отключить учётную запись; сеансы сотрудника завершаются сразу")
    StaffView deactivate(CurrentUser user, @PathVariable long id) {
        return StaffView.of(staff.deactivate(user, id));
    }

    @PostMapping("/{id}/activate")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Включить учётную запись")
    StaffView activate(CurrentUser user, @PathVariable long id) {
        return StaffView.of(staff.activate(user, id));
    }

    @PostMapping("/{id}/reset-password")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Сбросить пароль сотрудника; временный пароль показывается один раз")
    TemporaryPasswordResponse resetPassword(CurrentUser user, @PathVariable long id) {
        return new TemporaryPasswordResponse(staff.resetPassword(user, id));
    }

    @PutMapping("/{id}/permissions")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Задать делегированные права сотрудника")
    StaffView setPermissions(CurrentUser user, @PathVariable long id, @Valid @RequestBody PermissionsRequest request) {
        return StaffView.of(staff.setPermissions(user, id, request.permissions()));
    }
}
