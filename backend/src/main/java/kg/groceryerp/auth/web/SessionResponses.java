package kg.groceryerp.auth.web;

import java.util.List;
import kg.groceryerp.auth.application.SessionTokens;
import kg.groceryerp.shared.error.ApiProblem;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ProblemFactory;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** Ответы с токенами: тело {@link LoginResponse} и заголовок {@code Set-Cookie} с refresh-токеном. */
@Component
class SessionResponses {

    private final MeAssembler me;
    private final ProblemFactory problems;
    private final BusinessClock clock;

    SessionResponses(MeAssembler me, ProblemFactory problems, BusinessClock clock) {
        this.me = me;
        this.problems = problems;
        this.clock = clock;
    }

    ResponseEntity<LoginResponse> session(SessionTokens tokens, HttpStatus status) {
        HttpHeaders headers = RefreshCookies.headers(RefreshCookies.set(tokens.refresh(), clock.now()));
        LoginResponse body = new LoginResponse(tokens.access().value(), tokens.access().expiresInSeconds(),
                me.me(tokens.subject().storeId(), tokens.subject().userId()));
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    /** Ошибка refresh: вместе с ней браузер должен забыть недействительную cookie. */
    ResponseEntity<ApiProblem> refreshFailed(BusinessException e) {
        ApiProblem problem = problems.create(e.code(), e.params(), List.of());
        return ResponseEntity.status(problem.status())
                .headers(RefreshCookies.headers(RefreshCookies.clear()))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
