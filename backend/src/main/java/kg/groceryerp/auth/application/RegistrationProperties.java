package kg.groceryerp.auth.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param inviteCode пусто — регистрация открыта (D-016); иначе код нужен в запросе регистрации */
@ConfigurationProperties("grocery.registration")
public record RegistrationProperties(String inviteCode) {

    public boolean inviteRequired() {
        return inviteCode != null && !inviteCode.isBlank();
    }
}
