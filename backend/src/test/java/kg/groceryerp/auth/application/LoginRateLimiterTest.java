package kg.groceryerp.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.LoginProperties;
import org.junit.jupiter.api.Test;

/** SEC-008: не больше 10 попыток входа в минуту с одного IP; другие IP не затронуты. */
class LoginRateLimiterTest {

    @Test
    void SEC_008_eleventhAttemptFromSameIpIsLimited() {
        var limiter = new LoginRateLimiter(new LoginProperties(5, Duration.ofMinutes(15), Duration.ofMinutes(15), 10));
        for (int i = 0; i < 10; i++) {
            limiter.check("10.0.0.1");
        }
        assertThatThrownBy(() -> limiter.check("10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException business = (BusinessException) e;
                    assertThat(business.code()).isEqualTo(ErrorCode.RATE_LIMITED);
                    assertThat((Long) business.params().get("retryAfterSeconds")).isBetween(1L, 61L);
                });
        assertThatCode(() -> limiter.check("10.0.0.2")).doesNotThrowAnyException();
    }
}
