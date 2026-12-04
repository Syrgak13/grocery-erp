package kg.groceryerp.suppliers.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.suppliers.application.SupplierService;
import kg.groceryerp.suppliers.domain.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Поставщики (API.md §5.4). */
@RestController
@RequestMapping("/api/v1/suppliers")
@Tag(name = "Поставщики")
class SupplierController {

    private final SupplierService suppliers;

    SupplierController(SupplierService suppliers) {
        this.suppliers = suppliers;
    }

    @GetMapping
    @Authenticated
    @Operation(summary = "Список поставщиков; STAFF — только действующие, только id и name (FR-047)")
    List<SupplierView> list(CurrentUser user, @RequestParam(defaultValue = "false") boolean includeArchived) {
        return suppliers.list(user, includeArchived).stream().map(s -> view(user, s)).toList();
    }

    @GetMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Поставщик: контакты и сроки")
    SupplierOwnerView get(CurrentUser user, @PathVariable long id) {
        return SupplierOwnerView.of(suppliers.get(user, id));
    }

    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Создать поставщика (FR-041)")
    ResponseEntity<SupplierSaveResponse> create(CurrentUser user, @RequestBody SupplierRequest request) {
        var saved = suppliers.create(user, request.details());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new SupplierSaveResponse(SupplierOwnerView.of(saved.supplier()), saved.duplicateName()));
    }

    @PutMapping("/{id}")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Изменить поставщика; нужна version (API.md §1.4)")
    SupplierSaveResponse update(CurrentUser user, @PathVariable long id, @RequestBody SupplierRequest request) {
        if (request.version() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "version");
        }
        var saved = suppliers.update(user, id, request.details(), request.version());
        return new SupplierSaveResponse(SupplierOwnerView.of(saved.supplier()), saved.duplicateName());
    }

    @PostMapping("/{id}/archive")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "В архив: прошлые приёмки остаются, в новых поставщика выбрать нельзя (FR-042)")
    SupplierOwnerView archive(CurrentUser user, @PathVariable long id) {
        return SupplierOwnerView.of(suppliers.setActive(user, id, false));
    }

    @PostMapping("/{id}/restore")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Вернуть из архива")
    SupplierOwnerView restore(CurrentUser user, @PathVariable long id) {
        return SupplierOwnerView.of(suppliers.setActive(user, id, true));
    }

    private static SupplierView view(CurrentUser user, Supplier supplier) {
        return user.isOwner() ? SupplierOwnerView.of(supplier) : SupplierStaffView.of(supplier);
    }
}
