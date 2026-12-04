package kg.groceryerp.auth.web;

import java.time.Duration;
import java.time.Instant;
import kg.groceryerp.auth.application.RefreshSessions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * Cookie refresh-токена (SECURITY §2.3): {@code HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth}.
 * JavaScript её не видит, а браузер отправляет только на маршруты {@code /api/v1/auth/*}.
 * {@code Secure} действует и на {@code http://localhost} — браузеры считают его безопасным источником.
 */
final class RefreshCookies {

    static final String NAME = "refresh_token";
    static final String PATH = "/api/v1/auth";

    private RefreshCookies() {
    }

    static String set(RefreshSessions.IssuedRefresh refresh, Instant now) {
        long maxAge = Math.max(0, Duration.between(now, refresh.expiresAt()).toSeconds());
        return base(refresh.token()).maxAge(maxAge).build().toString();
    }

    static String clear() {
        return base("").maxAge(0).build().toString();
    }

    static HttpHeaders headers(String cookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.SET_COOKIE, cookie);
        return headers;
    }

    private static ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(PATH);
    }
}
