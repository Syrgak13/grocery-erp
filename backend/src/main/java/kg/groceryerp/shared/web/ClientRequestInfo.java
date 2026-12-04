package kg.groceryerp.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * IP и User-Agent текущего запроса для аудита и сеансов. IP берётся после обработки
 * {@code X-Forwarded-For} доверенным прокси (Nginx в сети internal, {@code forward-headers-strategy: native}).
 */
public final class ClientRequestInfo {

    private static final int MAX_USER_AGENT = 300;
    /**
     * IPv4 в точечной записи или IPv6 (есть двоеточие). Для таких строк {@link InetAddress#getByName}
     * разбирает литерал и не обращается к DNS; всё остальное в БД не пишется.
     */
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    private ClientRequestInfo() {
    }

    public static Optional<HttpServletRequest> currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return Optional.of(attributes.getRequest());
        }
        return Optional.empty();
    }

    /** IP клиента в виде литерала адреса или {@code null}. */
    public static String ip() {
        return currentRequest().map(HttpServletRequest::getRemoteAddr).map(ClientRequestInfo::normalizeIp).orElse(null);
    }

    public static String userAgent() {
        return currentRequest().map(request -> request.getHeader("User-Agent"))
                .map(agent -> agent.length() > MAX_USER_AGENT ? agent.substring(0, MAX_USER_AGENT) : agent)
                .orElse(null);
    }

    static String normalizeIp(String candidate) {
        if (candidate == null) {
            return null;
        }
        boolean literal = IPV4.matcher(candidate).matches()
                || (candidate.contains(":") && IPV6.matcher(candidate).matches());
        if (!literal) {
            return null;
        }
        try {
            return InetAddress.getByName(candidate).getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
