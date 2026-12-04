package kg.groceryerp.shared.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * SEC-001, ROLE_PERMISSIONS §4.1: «маршрут без объявления права не запускается». При старте
 * обходит все маршруты приложения и останавливает запуск, если у метода нет ровно одной аннотации
 * доступа или если набор публичных маршрутов разошёлся с {@link SecurityConfig#PUBLIC_PATHS}.
 */
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Component
class AccessAnnotationVerifier implements SmartInitializingSingleton {

    private final RequestMappingHandlerMapping mapping;

    AccessAnnotationVerifier(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping) {
        this.mapping = mapping;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<String> violations = verify(mapping.getHandlerMethods(), SecurityConfig.PUBLIC_PATHS);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("Access annotations are missing or inconsistent (SEC-001):\n  "
                    + String.join("\n  ", violations));
        }
    }

    static List<String> verify(Map<RequestMappingInfo, HandlerMethod> handlers, Set<String> publicPaths) {
        List<String> violations = new ArrayList<>();
        Set<String> declaredPublic = new TreeSet<>();
        handlers.forEach((info, method) -> {
            if (!AccessRules.isApplicationHandler(method)) {
                return;
            }
            List<Annotation> rules = AccessRules.declared(method);
            if (rules.size() != 1) {
                violations.add(method.getShortLogMessage() + " " + info.getPatternValues()
                        + " has " + rules.size() + " access annotations, expected exactly 1");
            } else if (rules.getFirst() instanceof PublicEndpoint) {
                declaredPublic.addAll(info.getPatternValues());
            }
            if (method.hasMethodAnnotation(AllowsTemporaryPassword.class)
                    && !rules.isEmpty() && rules.getFirst() instanceof PublicEndpoint) {
                violations.add(method.getShortLogMessage() + " is public; @AllowsTemporaryPassword makes no sense");
            }
        });
        if (!declaredPublic.equals(new TreeSet<>(publicPaths))) {
            violations.add("@PublicEndpoint routes " + declaredPublic
                    + " differ from SecurityConfig.PUBLIC_PATHS " + new TreeSet<>(publicPaths));
        }
        return violations;
    }
}
