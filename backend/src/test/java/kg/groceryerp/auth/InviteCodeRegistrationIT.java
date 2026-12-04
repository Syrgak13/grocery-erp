package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** D-016: если задан REGISTRATION_INVITE_CODE, регистрация требует код приглашения. */
@TestPropertySource(properties = "grocery.registration.invite-code=bishkek-2026")
class InviteCodeRegistrationIT extends ApiIntegrationTest {

    @Test
    void registrationRequiresInviteCodeWhenConfigured() {
        Map<String, Object> body = StoreRegistrationIT.request(ApiClient.uniqueLogin("invite"), ApiClient.STRONG_PASSWORD);
        var withoutCode = api.post("/api/v1/stores/register", null, body);
        assertThat(withoutCode.status()).isEqualTo(403);
        assertThat(withoutCode.code()).isEqualTo("INVITE_CODE_INVALID");

        body.put("inviteCode", "wrong");
        assertThat(api.post("/api/v1/stores/register", null, body).code()).isEqualTo("INVITE_CODE_INVALID");

        body.put("inviteCode", "bishkek-2026");
        assertThat(api.post("/api/v1/stores/register", null, body).status()).isEqualTo(201);
    }
}
