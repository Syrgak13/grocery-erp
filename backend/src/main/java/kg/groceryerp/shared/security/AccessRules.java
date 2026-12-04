package kg.groceryerp.shared.security;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

/** Чтение аннотаций доступа с метода контроллера (ROLE_PERMISSIONS §4.1). */
final class AccessRules {

    static final List<Class<? extends Annotation>> ACCESS_ANNOTATIONS =
            List.of(PublicEndpoint.class, Authenticated.class, RequiresRole.class, RequiresPermission.class);

    private AccessRules() {
    }

    static List<Annotation> declared(HandlerMethod method) {
        return ACCESS_ANNOTATIONS.stream()
                .flatMap(type -> Stream.ofNullable(AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), type)))
                .map(Annotation.class::cast)
                .toList();
    }

    /** Наши контроллеры, а не встроенные (springdoc, BasicErrorController). */
    static boolean isApplicationHandler(HandlerMethod method) {
        return method.getBeanType().getPackageName().startsWith("kg.groceryerp.");
    }
}
