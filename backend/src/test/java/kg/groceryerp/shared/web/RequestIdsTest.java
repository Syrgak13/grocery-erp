package kg.groceryerp.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestIdsTest {

    @Test
    void acceptsOnlyCanonicalUuid() {
        assertThat(RequestIds.isValid(UUID.randomUUID().toString())).isTrue();
        assertThat(RequestIds.isValid(UUID.randomUUID().toString().toUpperCase())).isTrue();
        assertThat(RequestIds.isValid(null)).isFalse();
        assertThat(RequestIds.isValid("")).isFalse();
        assertThat(RequestIds.isValid("not-a-uuid")).isFalse();
        assertThat(RequestIds.isValid("1-1-1-1-1")).isFalse();
        assertThat(RequestIds.isValid("00000000-0000-0000-0000-00000000000\n")).isFalse();
    }
}
