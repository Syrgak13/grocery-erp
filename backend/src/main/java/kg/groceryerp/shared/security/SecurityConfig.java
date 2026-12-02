package kg.groceryerp.shared.security;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Базовая безопасность Sprint 0 (SECURITY.md): всё закрыто по умолчанию.
 * <ul>
 *   <li>без серверных сессий — аутентификация будет по JWT (ADR-0005, Sprint 1);</li>
 *   <li>CSRF Spring отключён: его заменяют SameSite=Strict, X-Requested-With и проверка Origin
 *       на маршрутах refresh-cookie (SECURITY §5, Sprint 1);</li>
 *   <li>CORS не включается: SPA и API на одном домене;</li>
 *   <li>открыты только проверки здоровья и, в профиле dev, OpenAPI.</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemResponseWriter problemWriter,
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
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
                    if (openApiEnabled) {
                        auth.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                                .permitAll();
                    }
                    auth.anyRequest().authenticated();
                });
        return http.build();
    }

    /**
     * Пустое хранилище пользователей: отключает генерацию пароля Spring Boot по умолчанию.
     * Настоящие пользователи и JWT появятся в Sprint 1.
     */
    @Bean
    UserDetailsService noUsers() {
        return new InMemoryUserDetailsManager();
    }
}
