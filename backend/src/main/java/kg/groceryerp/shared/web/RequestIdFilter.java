package kg.groceryerp.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Присваивает каждому запросу {@code X-Request-Id} (API.md §1): берёт id от Nginx,
 * если это корректный UUID, иначе создаёт новый. Кладёт id в MDC (журнал) и в заголовок ответа.
 * Стоит первым, до фильтров безопасности, чтобы 401/403 тоже несли id.
 * По завершении пишет одну строку журнала: метод, путь, статус, длительность (SECURITY §8.3).
 * Строка запроса и тела не пишутся — в них могут быть персональные данные и токены.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(RequestIds.HEADER);
        String requestId = RequestIds.isValid(incoming) ? incoming.toLowerCase() : UUID.randomUUID().toString();
        MDC.put(RequestIds.MDC_KEY, requestId);
        response.setHeader(RequestIds.HEADER, requestId);
        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (!request.getRequestURI().startsWith("/actuator/health")) {
                long durationMs = (System.nanoTime() - started) / 1_000_000;
                log.info("{} {} -> {} in {} ms", request.getMethod(), request.getRequestURI(), response.getStatus(), durationMs);
            }
            MDC.remove(RequestIds.MDC_KEY);
        }
    }
}
