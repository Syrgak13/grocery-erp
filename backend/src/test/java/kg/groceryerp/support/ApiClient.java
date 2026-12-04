package kg.groceryerp.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Тонкий HTTP-клиент для интеграционных тестов API: JSON, Bearer, cookie refresh-токена. */
public final class ApiClient {

    private static final AtomicLong SEQUENCE = new AtomicLong(System.nanoTime() % 1_000_000);
    public static final String STRONG_PASSWORD = "Kassa-Tokmok-2026";

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    private final int port;

    public ApiClient(int port) {
        this.port = port;
    }

    /** Уникальный логин: тесты делят одну БД. */
    public static String uniqueLogin(String prefix) {
        return (prefix + "." + SEQUENCE.incrementAndGet()).toLowerCase();
    }

    public Response get(String path, String token) {
        return send("GET", path, token, null, Map.of());
    }

    public Response post(String path, String token, Object body) {
        return send("POST", path, token, body, Map.of());
    }

    public Response put(String path, String token, Object body) {
        return send("PUT", path, token, body, Map.of());
    }

    public Response send(String method, String path, String token, Object body, Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            headers.forEach(builder::header);
            if (body != null) {
                builder.header("Content-Type", "application/json");
                String text = body instanceof String raw ? raw : json.writeValueAsString(body);
                builder.method(method, HttpRequest.BodyPublishers.ofString(text));
            } else if (method.equals("POST") || method.equals("PUT")) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            boolean isJson = response.headers().firstValue("Content-Type").map(t -> t.contains("json")).orElse(true);
            JsonNode node = response.body() == null || response.body().isBlank() || !isJson
                    ? json.nullNode() : json.readTree(response.body());
            return new Response(response.statusCode(), node, response.body(), response.headers().map());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** multipart/form-data с одним файлом в поле {@code file} (импорт CSV). */
    public Response upload(String path, String token, String fileName, byte[] content) {
        try {
            String boundary = "----grocery" + System.nanoTime();
            var out = new java.io.ByteArrayOutputStream();
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                    + "\"\r\nContent-Type: text/csv\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.write(content);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            boolean isJson = response.headers().firstValue("Content-Type").map(t -> t.contains("json")).orElse(true);
            JsonNode node = response.body() == null || response.body().isBlank() || !isJson
                    ? json.nullNode() : json.readTree(response.body());
            return new Response(response.statusCode(), node, response.body(), response.headers().map());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Регистрация магазина; возвращает сеанс владельца. */
    public Session registerStore(String login) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("storeName", "Магазин " + login);
        body.put("address", "Бишкек, ул. Токтогула, 1");
        body.put("ownerFullName", "Владелец " + login);
        body.put("login", login);
        body.put("password", STRONG_PASSWORD);
        body.put("acceptTerms", true);
        Response response = post("/api/v1/stores/register", null, body);
        if (response.status() != 201) {
            throw new IllegalStateException("Registration failed: " + response.status() + " " + response.raw());
        }
        return Session.of(response);
    }

    public Response login(String login, String password) {
        return post("/api/v1/auth/login", null, Map.of("login", login, "password", password));
    }

    public Session loginOk(String login, String password) {
        Response response = login(login, password);
        if (response.status() != 200) {
            throw new IllegalStateException("Login failed: " + response.status() + " " + response.raw());
        }
        return Session.of(response);
    }

    /** Сотрудник, который уже сменил временный пароль и может работать. */
    public Session createActiveStaff(Session owner, String login) {
        Response created = post("/api/v1/users", owner.accessToken(),
                Map.of("fullName", "Кассир " + login, "login", login, "temporaryPassword", "Vremennyi-77"));
        if (created.status() != 201) {
            throw new IllegalStateException("Create staff failed: " + created.status() + " " + created.raw());
        }
        Session temporary = loginOk(login, "Vremennyi-77");
        Response changed = post("/api/v1/auth/change-password", temporary.accessToken(),
                Map.of("currentPassword", "Vremennyi-77", "newPassword", STRONG_PASSWORD));
        if (changed.status() != 200) {
            throw new IllegalStateException("Change password failed: " + changed.status() + " " + changed.raw());
        }
        return Session.of(changed);
    }

    public Response refresh(String refreshCookie) {
        return send("POST", "/api/v1/auth/refresh", null, null,
                Map.of("Cookie", "refresh_token=" + refreshCookie, "X-Requested-With", "grocery-erp"));
    }

    public record Response(int status, JsonNode body, String raw, Map<String, List<String>> headers) {

        public Optional<String> header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .flatMap(entry -> entry.getValue().stream())
                    .findFirst();
        }

        public String code() {
            return body.path("code").asString();
        }

        /** Значение refresh-токена из Set-Cookie или пустая строка, если cookie очищена. */
        public Optional<String> refreshCookie() {
            return header("Set-Cookie").filter(cookie -> cookie.startsWith("refresh_token="))
                    .map(cookie -> cookie.substring("refresh_token=".length(), cookie.indexOf(';')));
        }
    }

    public record Session(String accessToken, String refreshCookie, long userId, long storeId, JsonNode me) {

        static Session of(Response response) {
            JsonNode user = response.body().path("user");
            return new Session(response.body().path("accessToken").asString(),
                    response.refreshCookie().orElseThrow(), user.path("id").asLong(),
                    user.path("store").path("id").asLong(), user);
        }
    }
}
