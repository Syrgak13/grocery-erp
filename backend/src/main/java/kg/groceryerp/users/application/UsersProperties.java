package kg.groceryerp.users.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param maxActivePerStore не больше 10 активных учётных записей в магазине (FR-016, CON-008) */
@ConfigurationProperties("grocery.users")
public record UsersProperties(@DefaultValue("10") int maxActivePerStore) {
}
