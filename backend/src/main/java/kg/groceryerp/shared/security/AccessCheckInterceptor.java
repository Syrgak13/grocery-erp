package kg.groceryerp.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Проверка роли и права для каждого маршрута (FR-004, SEC-001) по аннотации метода контроллера.
 * Порядок (ROLE_PERMISSIONS §4.2): 401 — фильтры Spring Security; затем временный пароль → 403
 * {@code AUTH_PASSWORD_CHANGE_REQUIRED}; затем роль/право → 403 {@code ACCESS_DENIED} без данных.
 * Отказы пишутся в аудит (SECURITY §3.1). Маршрут без аннотации сюда не попадёт — приложение
 * не запустится ({@link AccessAnnotationVerifier}); на всякий случай такой маршрут тоже запрещён.
 */
@Component
class AccessCheckInterceptor implements HandlerInterceptor {

    private final AuditLog audit;

    AccessCheckInterceptor(AuditLog audit) {
        this.audit = audit;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || !AccessRules.isApplicationHandler(method)) {
            return true;
        }
        List<Annotation> rules = AccessRules.declared(method);
        if (rules.size() != 1) {
            throw new AccessDeniedException("Route has no single access annotation");
        }
        Annotation rule = rules.getFirst();
        if (rule instanceof PublicEndpoint) {
            return true;
        }
        CurrentUser user = currentUser();
        if (user.mustChangePassword() && !method.hasMethodAnnotation(AllowsTemporaryPassword.class)) {
            throw new BusinessException(ErrorCode.AUTH_PASSWORD_CHANGE_REQUIRED);
        }
        boolean allowed = switch (rule) {
            case Authenticated ignored -> true;
            case RequiresRole roles -> Arrays.asList(roles.value()).contains(user.role());
            case RequiresPermission permission -> user.has(permission.value());
            default -> false;
        };
        if (!allowed) {
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.ACCESS_DENIED)
                    .change(null, Map.of("method", request.getMethod(), "route", routeOf(request))));
            throw new AccessDeniedException("Access denied");
        }
        return true;
    }

    static CurrentUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof CurrentUserAuthentication current) {
            return current.getPrincipal();
        }
        throw new AuthenticationCredentialsNotFoundException("No authenticated user");
    }

    /** Шаблон маршрута ({@code /api/v1/users/{id}}), а не путь с id — в журнале не нужны чужие значения. */
    private static String routeOf(HttpServletRequest request) {
        Object pattern = request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern != null ? pattern.toString() : request.getRequestURI();
    }
}
