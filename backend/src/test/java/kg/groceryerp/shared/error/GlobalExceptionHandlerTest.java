package kg.groceryerp.shared.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import kg.groceryerp.shared.money.Money;
import kg.groceryerp.shared.money.Quantity;
import kg.groceryerp.shared.time.TimeConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** S0-AC-05: формат ошибок RFC 9457 для бизнес-ошибок, валидации и непредвиденных исключений. */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.ProbeController.class,
        // Проверки доступа и JWT здесь не нужны: тест про формат ошибок, фильтры отключены
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "kg\\.groceryerp\\.shared\\.security\\..*"))
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, ProblemFactory.class, ProblemMessages.class, TimeConfig.class,
        GlobalExceptionHandlerTest.ProbeController.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void rateLimitedHasRetryAfterHeader() throws Exception {
        mvc.perform(get("/probe/limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.message").value("Слишком много запросов. Повторите через 42 с."));
    }

    @Test
    void fieldBusinessErrorIsListedInErrors() throws Exception {
        mvc.perform(get("/probe/field"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_COMMON"))
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.errors[0].code").value("PASSWORD_TOO_COMMON"));
    }

    @Test
    void businessExceptionBecomesProblemWithCodeAndParams() throws Exception {
        mvc.perform(get("/probe/business"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/not-found"))
                .andExpect(jsonPath("$.title").value("Не найдено"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Запрошенный объект не найден."))
                .andExpect(jsonPath("$.params.entity").value("product"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void messageTemplateIsFilledWithParams() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Молоко\",\"barcode\":\"123\",\"price\":\"10.00\",\"quantity\":\"1.2345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_QUANTITY_SCALE"))
                .andExpect(jsonPath("$.message").value("Количество должно быть числом не более чем с 3 знаками после запятой."));
    }

    @Test
    void beanValidationErrorsAreListedPerField() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"barcode\":\"12ab\",\"price\":\"10.00\",\"quantity\":\"1\",\"note\":\"" + "x".repeat(21) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("VALIDATION_REQUIRED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'barcode')].code").value("VALIDATION_PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'note')].code").value("VALIDATION_RANGE"))
                .andExpect(jsonPath("$.errors[?(@.field == 'note')].params.max").value("20"));
    }

    @Test
    void moneyWithTooManyDecimalsIsRejectedNotRounded() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Хлеб\",\"barcode\":\"1\",\"price\":\"10.005\",\"quantity\":\"1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_AMOUNT"));
    }

    @Test
    void malformedJsonIsFormatError() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FORMAT"));
    }

    @Test
    void unsupportedMediaType() throws Exception {
        mvc.perform(post("/probe/body").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void wrongMethodIs405() throws Exception {
        mvc.perform(post("/probe/business"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void unknownPathIs404Problem() throws Exception {
        mvc.perform(get("/probe/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void unexpectedExceptionHidesInternals() throws Exception {
        mvc.perform(get("/probe/crash"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(content().string(not(containsString("secret-sql"))))
                .andExpect(content().string(not(containsString("at kg.groceryerp"))));
    }

    record ProbeBody(
            @NotBlank String name,
            @Pattern(regexp = "\\d+") String barcode,
            Money price,
            Quantity quantity,
            @Size(max = 20) String note) {
    }

    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @GetMapping("/business")
        void business() {
            throw new BusinessException(ErrorCode.NOT_FOUND, Map.of("entity", "product"));
        }

        @PostMapping("/body")
        void body(@Valid @RequestBody ProbeBody body) {
        }

        @GetMapping("/limited")
        void limited() {
            throw new BusinessException(ErrorCode.RATE_LIMITED, Map.of("retryAfterSeconds", 42L));
        }

        @GetMapping("/field")
        void field() {
            throw BusinessException.forField(ErrorCode.PASSWORD_TOO_COMMON, "newPassword");
        }

        @GetMapping("/crash")
        void crash() {
            throw new IllegalStateException("select * from secret-sql");
        }
    }
}
