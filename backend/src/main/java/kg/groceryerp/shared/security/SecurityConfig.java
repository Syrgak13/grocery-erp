package kg.groceryerp.shared.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import jakarta.servlet.DispatcherType;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Безопасность HTTP (SECURITY.md): всё закрыто по умолчанию.
 * <ul>
 *   <li>без серверных сессий — access JWT в заголовке {@code Authorization: Bearer} (ADR-0005);</li>
 *   <li>CSRF Spring отключён: браузер не добавляет заголовок Authorization сам, а маршрут refresh
 *       с cookie защищён SameSite=Strict, {@code X-Requested-With} и проверкой Origin (SECURITY §5);</li>
 *   <li>CORS не включается: SPA и API на одном домене;</li>
 *   <li>без входа доступны три маршрута API, проверки здоровья и, в профиле dev, OpenAPI.</li>
 * </ul>
 * Роль и права проверяет {@link AccessCheckInterceptor} по аннотации каждого маршрута.
 */
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Configuration
public class SecurityConfig {

    /** Публичные маршруты API (API.md §1). Совпадение с {@link PublicEndpoint} проверяется при старте. */
    public static final Set<String> PUBLIC_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/stores/register");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemResponseWriter problemWriter,
                                            JwtDecoder jwtDecoder, JwtCurrentUserConverter currentUserConverter,
                                            @Value("${springdoc.api-docs.enabled:false}") boolean openApiEnabled)
            throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(problemWriter)
                        .accessDeniedHandler(problemWriter))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .bearerTokenResolver(bearerTokenResolver())
                        .authenticationEntryPoint(problemWriter)
                        .accessDeniedHandler(problemWriter)
                        .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(currentUserConverter)))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
                    auth.requestMatchers(HttpMethod.POST, PUBLIC_PATHS.toArray(String[]::new)).permitAll();
                    if (openApiEnabled) {
                        auth.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                                .permitAll();
                    }
                    auth.anyRequest().authenticated();
                });
        return http.build();
    }

    /**
     * На публичных маршрутах заголовок Authorization игнорируется: устаревший access-токен
     * не должен мешать входу или обновлению сеанса.
     */
    private static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
        return request -> PUBLIC_PATHS.contains(request.getRequestURI()) ? null : delegate.resolve(request);
    }
}
