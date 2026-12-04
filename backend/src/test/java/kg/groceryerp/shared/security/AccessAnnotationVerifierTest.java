package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

/** SEC-001, ROLE_PERMISSIONS §4.1: маршрут без аннотации доступа не даёт приложению запуститься. */
class AccessAnnotationVerifierTest {

    static class Probe {
        @Authenticated
        public void annotated() {
        }

        public void forgotten() {
        }

        @Authenticated
        @RequiresRole(Role.OWNER)
        public void twoRules() {
        }

        @PublicEndpoint
        public void login() {
        }
    }

    @Test
    void SEC_001_methodWithoutAccessAnnotationIsReported() throws Exception {
        var violations = AccessAnnotationVerifier.verify(handlers(
                "GET /annotated", "annotated", "GET /forgotten", "forgotten"), Set.of());

        assertThat(violations).hasSize(1);
        assertThat(violations.getFirst()).contains("forgotten").contains("0 access annotations");
    }

    @Test
    void twoAccessAnnotationsAreAmbiguous() throws Exception {
        var violations = AccessAnnotationVerifier.verify(handlers("GET /two", "twoRules"), Set.of());
        assertThat(violations).singleElement().asString().contains("2 access annotations");
    }

    @Test
    void publicRoutesMustMatchSecurityConfig() throws Exception {
        assertThat(AccessAnnotationVerifier.verify(handlers("POST /login", "login"), Set.of("/login"))).isEmpty();
        assertThat(AccessAnnotationVerifier.verify(handlers("POST /login", "login"), Set.of()))
                .singleElement().asString().contains("differ from SecurityConfig.PUBLIC_PATHS");
        assertThat(AccessAnnotationVerifier.verify(handlers("GET /annotated", "annotated"), Set.of("/login")))
                .singleElement().asString().contains("differ");
    }

    @Test
    void realPublicPathsAreTheThreeFromApiSpec() {
        assertThat(SecurityConfig.PUBLIC_PATHS).containsExactlyInAnyOrder(
                "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/stores/register");
    }

    private static Map<RequestMappingInfo, HandlerMethod> handlers(String... routeAndMethod) throws Exception {
        Map<RequestMappingInfo, HandlerMethod> result = new LinkedHashMap<>();
        for (int i = 0; i < routeAndMethod.length; i += 2) {
            String[] route = routeAndMethod[i].split(" ");
            Method method = Probe.class.getMethod(routeAndMethod[i + 1]);
            RequestMappingInfo info = RequestMappingInfo.paths(route[1])
                    .methods(RequestMethod.valueOf(route[0])).build();
            result.put(info, new HandlerMethod(new Probe(), method));
        }
        return result;
    }

    @SuppressWarnings("unused")
    private static final List<Class<?>> USED = List.of(Probe.class);
}
