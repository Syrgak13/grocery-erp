package kg.groceryerp.shared.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kg.groceryerp.shared.error.ApiProblem;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.error.ProblemFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ответы 401 и 403 из фильтров безопасности в том же формате RFC 9457, что и остальные ошибки.
 * Фильтры работают до контроллеров, поэтому {@code @RestControllerAdvice} их не видит.
 */
@Component
class ProblemResponseWriter implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ProblemFactory problems;
    private final JsonMapper jsonMapper;

    ProblemResponseWriter(ProblemFactory problems, JsonMapper jsonMapper) {
        this.problems = problems;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void commence(jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        write(response, problems.create(ErrorCode.UNAUTHENTICATED));
    }

    @Override
    public void handle(jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        write(response, problems.create(ErrorCode.ACCESS_DENIED));
    }

    private void write(HttpServletResponse response, ApiProblem problem) throws IOException {
        response.setStatus(problem.status());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        jsonMapper.writeValue(response.getOutputStream(), problem);
    }
}
