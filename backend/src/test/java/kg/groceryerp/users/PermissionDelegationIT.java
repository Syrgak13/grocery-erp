package kg.groceryerp.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * AC-STORE-05 (часть Sprint 1), FR-015, BR-212: право действует без повторного входа.
 * Маршрутов приёмки ещё нет (Sprint 3), поэтому проверяется, что тот же access-токен сразу
 * видит новые права в профиле, а матрица прав (RoleMatrixIT) проверяет сам механизм отказа.
 */
class PermissionDelegationIT extends ApiIntegrationTest {

    @Test
    void AC_STORE_05_grantedPermissionAppliesWithoutNewLogin() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("perm"));
        assertThat(api.get("/api/v1/auth/me", staff.accessToken()).body().path("permissions").size()).isZero();

        var granted = api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of("purchase.receive", "stock.count")));
        assertThat(granted.status()).isEqualTo(200);

        var me = api.get("/api/v1/auth/me", staff.accessToken()).body();
        assertThat(me.path("permissions").valueStream().map(node -> node.asString()))
                .containsExactlyInAnyOrder("purchase.receive", "stock.count");

        api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of("stock.count")));
        assertThat(api.get("/api/v1/auth/me", staff.accessToken()).body().path("permissions")
                .valueStream().map(node -> node.asString())).containsExactly("stock.count");
    }

    @Test
    void unknownPermissionIsRejectedAndOwnerPermissionsAreImplicit() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("perm"));

        var unknown = api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of("store.delete")));
        assertThat(unknown.status()).isEqualTo(400);

        var forOwner = api.put("/api/v1/users/" + owner.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of()));
        assertThat(forOwner.code()).isEqualTo("USER_NOT_STAFF");
    }
}
