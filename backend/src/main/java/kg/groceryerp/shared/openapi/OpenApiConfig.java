package kg.groceryerp.shared.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import kg.groceryerp.shared.security.CurrentUser;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Описание API для springdoc (ARCHITECTURE §5.9). Спецификация публикуется только в профиле dev;
 * в CI она сравнивается с закоммиченной {@code docs/api/openapi.json} (NFR-052).
 * Сервер задан явно, чтобы файл не зависел от порта, на котором запущено приложение.
 */
@Configuration
public class OpenApiConfig {

    static final String BEARER = "bearerAuth";

    static {
        // CurrentUser подставляется из токена (BR-121), это не параметр запроса
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
    }

    @Bean
    OpenAPI groceryErpOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Grocery ERP API")
                        .version("v1")
                        .description("API веб-ERP для малых продуктовых магазинов. Ошибки — RFC 9457 (application/problem+json)."))
                .servers(List.of(new Server().url("/").description("Тот же домен, что и интерфейс")))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
