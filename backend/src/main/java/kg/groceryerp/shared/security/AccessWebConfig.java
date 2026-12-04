package kg.groceryerp.shared.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Configuration
class AccessWebConfig implements WebMvcConfigurer {

    private final AccessCheckInterceptor accessCheck;
    private final CurrentUserArgumentResolver currentUserResolver;

    AccessWebConfig(AccessCheckInterceptor accessCheck, CurrentUserArgumentResolver currentUserResolver) {
        this.accessCheck = accessCheck;
        this.currentUserResolver = currentUserResolver;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accessCheck).addPathPatterns("/api/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserResolver);
    }
}
