package kg.groceryerp.auth.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kg.groceryerp.auth.application.AuthService;
import kg.groceryerp.shared.security.PublicEndpoint;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Регистрация магазина (API.md §5.2, FR-009). Маршрут в модуле auth, потому что ответ — как у входа:
 * новый владелец сразу получает сеанс.
 */
@RestController
@Tag(name = "Магазин")
class RegistrationController {

    private final AuthService auth;
    private final SessionResponses responses;

    RegistrationController(AuthService auth, SessionResponses responses) {
        this.auth = auth;
        this.responses = responses;
    }

    @PostMapping("/api/v1/stores/register")
    @PublicEndpoint
    @Operation(summary = "Зарегистрировать магазин и первого владельца; ответ — как у входа")
    @SecurityRequirements
    ResponseEntity<LoginResponse> register(@Valid @RequestBody RegisterStoreRequest request) {
        return responses.session(auth.register(request.storeName(), request.address(), request.ownerFullName(),
                request.login(), request.password(), request.inviteCode()), HttpStatus.CREATED);
    }
}
