package kg.groceryerp.shared.error;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.web.RequestIds;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** Собирает {@link ApiProblem} из кода ошибки; используется обработчиком ошибок и фильтрами безопасности. */
@Component
public class ProblemFactory {

    private final ProblemMessages messages;
    private final Clock clock;

    public ProblemFactory(ProblemMessages messages, Clock clock) {
        this.messages = messages;
        this.clock = clock;
    }

    public ApiProblem create(ErrorCode code, Map<String, Object> params, List<FieldErrorView> errors) {
        return new ApiProblem(
                code.typeUri(),
                messages.title(code),
                code.status().value(),
                code.name(),
                messages.message(code, params),
                params,
                errors,
                RequestIds.current(),
                Instant.now(clock));
    }

    public ApiProblem create(ErrorCode code) {
        return create(code, Map.of(), List.of());
    }

    public ResponseEntity<ApiProblem> response(ApiProblem problem) {
        return ResponseEntity.status(problem.status())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
