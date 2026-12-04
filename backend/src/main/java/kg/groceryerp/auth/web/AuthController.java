package kg.groceryerp.auth.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import kg.groceryerp.auth.application.AuthService;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.security.AllowsTemporaryPassword;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.PublicEndpoint;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Вход и сеансы (API.md §5.1). Тела этих запросов не пишутся в журнал (SECURITY §8.3). */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Вход и сеансы")
class AuthController {

    private final AuthService auth;
    private final MeAssembler me;
    private final RefreshRequestGuard refreshGuard;
    private final SessionResponses responses;

    AuthController(AuthService auth, MeAssembler me, RefreshRequestGuard refreshGuard, SessionResponses responses) {
        this.auth = auth;
        this.me = me;
        this.refreshGuard = refreshGuard;
        this.responses = responses;
    }

    @PostMapping("/login")
    @PublicEndpoint
    @Operation(summary = "Вход: access-токен в теле, refresh-токен в httpOnly cookie")
    @SecurityRequirements
    ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return responses.session(auth.login(request.login(), request.password()), HttpStatus.OK);
    }

    @PostMapping("/refresh")
    @PublicEndpoint
    @Operation(summary = "Новый access-токен по cookie (ротация refresh). Нужен заголовок X-Requested-With: grocery-erp")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = LoginResponse.class)))
    ResponseEntity<?> refresh(HttpServletRequest request,
                              @Parameter(hidden = true)
                              @CookieValue(name = RefreshCookies.NAME, required = false) String token) {
        refreshGuard.check(request);
        try {
            return responses.session(auth.refresh(token), HttpStatus.OK);
        } catch (BusinessException e) {
            return responses.refreshFailed(e);
        }
    }

    @PostMapping("/logout")
    @Authenticated
    @AllowsTemporaryPassword
    @Operation(summary = "Выход: отзыв сеанса этого браузера")
    ResponseEntity<Void> logout(CurrentUser user,
                                @Parameter(hidden = true)
                                @CookieValue(name = RefreshCookies.NAME, required = false) String token) {
        auth.logout(user, token);
        return ResponseEntity.noContent().headers(RefreshCookies.headers(RefreshCookies.clear())).build();
    }

    @PostMapping("/logout-all")
    @Authenticated
    @AllowsTemporaryPassword
    @Operation(summary = "Выйти на всех устройствах")
    ResponseEntity<Void> logoutAll(CurrentUser user) {
        auth.logoutEverywhere(user);
        return ResponseEntity.noContent().headers(RefreshCookies.headers(RefreshCookies.clear())).build();
    }

    @GetMapping("/me")
    @Authenticated
    @AllowsTemporaryPassword
    @Operation(summary = "Профиль: роль, права, магазин, бизнес-дата, нужно ли сменить пароль")
    MeResponse me(CurrentUser user) {
        return me.me(user.storeId(), user.userId());
    }

    @PostMapping("/change-password")
    @Authenticated
    @AllowsTemporaryPassword
    @Operation(summary = "Сменить свой пароль; другие сеансы завершаются, этому браузеру — новые токены")
    ResponseEntity<LoginResponse> changePassword(CurrentUser user, @Valid @RequestBody ChangePasswordRequest request) {
        return responses.session(auth.changePassword(user, request.currentPassword(), request.newPassword()),
                HttpStatus.OK);
    }
}
