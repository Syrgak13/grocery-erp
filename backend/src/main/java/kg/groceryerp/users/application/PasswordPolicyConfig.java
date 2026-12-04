package kg.groceryerp.users.application;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import kg.groceryerp.users.domain.PasswordPolicy;
import kg.groceryerp.users.domain.TemporaryPasswords;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Политика паролей со списком распространённых паролей (SECURITY §2.1, ASVS V2.1.7).
 * Список — {@code security/common-passwords.txt}: пароли длиной 8+ из «10k-most-common» SecLists (MIT);
 * более короткие и так отклоняются правилом длины. Строки с {@code #} — комментарии.
 */
@Configuration
@EnableConfigurationProperties(UsersProperties.class)
class PasswordPolicyConfig {

    static final String COMMON_PASSWORDS = "security/common-passwords.txt";

    @Bean
    PasswordPolicy passwordPolicy() {
        return new PasswordPolicy(loadCommonPasswords());
    }

    @Bean
    TemporaryPasswords temporaryPasswords() {
        return new TemporaryPasswords();
    }

    static Set<String> loadCommonPasswords() {
        try (InputStream in = PasswordPolicyConfig.class.getClassLoader().getResourceAsStream(COMMON_PASSWORDS)) {
            if (in == null) {
                throw new IllegalStateException(COMMON_PASSWORDS + " not found on classpath");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                return reader.lines()
                        .map(String::strip)
                        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                        .map(line -> line.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toUnmodifiableSet());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
