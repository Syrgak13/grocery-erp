package kg.groceryerp.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import kg.groceryerp.users.application.OperatorPasswordReset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-008, D-011: пароль OWNER сбрасывает оператор командой вне HTTP; сеансы владельца завершаются. */
class OperatorPasswordResetIT extends ApiIntegrationTest {

    @Autowired
    OperatorPasswordReset reset;

    @Test
    void operatorResetsOwnerPassword() {
        String login = ApiClient.uniqueLogin("forgot");
        var owner = api.registerStore(login);

        String temporary = reset.resetOwnerPassword(login.toUpperCase());

        assertThat(temporary).hasSize(12);
        assertThat(api.get("/api/v1/auth/me", owner.accessToken()).status()).isEqualTo(401);
        var withTemporary = api.login(login, temporary);
        assertThat(withTemporary.status()).isEqualTo(200);
        assertThat(withTemporary.body().path("user").path("mustChangePassword").asBoolean()).isTrue();
    }

    @Test
    void operatorCommandIsOnlyForOwners() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        String staffLogin = ApiClient.uniqueLogin("notowner");
        api.createActiveStaff(owner, staffLogin);
        assertThatThrownBy(() -> reset.resetOwnerPassword(staffLogin)).isInstanceOf(IllegalArgumentException.class);
    }
}
