package kg.groceryerp.users.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TemporaryPasswordsTest {

    @Test
    void temporaryPasswordHasTwelveUnambiguousCharacters() {
        TemporaryPasswords generator = new TemporaryPasswords();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String password = generator.generate();
            assertThat(password).hasSize(12).matches("[A-HJ-NP-Za-km-z2-9]{12}");
            seen.add(password);
        }
        assertThat(seen).hasSize(200);
    }
}
