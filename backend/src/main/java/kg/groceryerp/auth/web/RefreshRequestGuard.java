package kg.groceryerp.auth.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import kg.groceryerp.auth.application.AuthProperties;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Защита маршрута refresh от CSRF (SECURITY §5): браузер отправляет cookie сам, поэтому кроме
 * {@code SameSite=Strict} нужны заголовок {@code X-Requested-With: grocery-erp} (обычная HTML-форма
 * не может его добавить) и {@code Origin} (или {@code Referer}) с того же сайта.
 * Тот же сайт — тот же {@code Host}, что видит backend (Nginx передаёт его как есть), либо адрес
 * из {@code grocery.security.refresh.allowed-origins}.
 */
@Component
class RefreshRequestGuard {

    static final String HEADER = "X-Requested-With";
    static final String HEADER_VALUE = "grocery-erp";

    private final List<String> allowedOrigins;

    RefreshRequestGuard(AuthProperties properties) {
        this.allowedOrigins = properties.allowedOrigins().stream()
                .map(origin -> origin.strip().toLowerCase(Locale.ROOT))
                .toList();
    }

    void check(HttpServletRequest request) {
        if (!HEADER_VALUE.equals(request.getHeader(HEADER))) {
            throw new BusinessException(ErrorCode.CSRF_REJECTED);
        }
        String source = request.getHeader("Origin");
        if (source == null || source.equals("null")) {
            source = request.getHeader("Referer");
        }
        if (source == null) {
            // Не браузер (браузер присылает Origin на POST); cookie такому клиенту не досталась бы сама
            return;
        }
        if (!sameSite(source, request.getHeader("Host"))) {
            throw new BusinessException(ErrorCode.CSRF_REJECTED);
        }
    }

    private boolean sameSite(String source, String host) {
        try {
            URI uri = URI.create(source.strip());
            if (uri.getHost() == null) {
                return false;
            }
            String origin = (uri.getScheme() + "://" + uri.getRawAuthority()).toLowerCase(Locale.ROOT);
            if (allowedOrigins.contains(origin)) {
                return true;
            }
            return host != null && uri.getRawAuthority().equalsIgnoreCase(host.strip());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
