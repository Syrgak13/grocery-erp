package kg.groceryerp.stores.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.stores.application.StoreService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Магазин и настройки (API.md §5.2). Регистрация магазина — в модуле auth: она сразу выполняет вход. */
@RestController
@RequestMapping("/api/v1/store")
@Tag(name = "Магазин")
class StoreController {

    private final StoreService stores;

    StoreController(StoreService stores) {
        this.stores = stores;
    }

    @GetMapping
    @Authenticated
    @Operation(summary = "Магазин и настройки; STAFF получает сокращённый набор полей")
    StoreView get(CurrentUser user) {
        var snapshot = stores.get(user);
        return user.isOwner() ? StoreOwnerView.of(snapshot) : StoreStaffView.of(snapshot);
    }

    @PutMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить магазин и настройки (валюту и часовой пояс изменить нельзя)")
    StoreOwnerView update(CurrentUser user, @Valid @RequestBody UpdateStoreRequest request) {
        return StoreOwnerView.of(stores.update(user, request.toUpdate()));
    }
}
