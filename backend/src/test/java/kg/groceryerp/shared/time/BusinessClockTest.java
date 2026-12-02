package kg.groceryerp.shared.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Бизнес-дата считается в Asia/Bishkek (UTC+6), хранение — в UTC (BR-180, DIR-010). */
class BusinessClockTest {

    @Test
    void lateEveningUtcIsNextBusinessDayInBishkek() {
        // 26.11.2026 18:30 UTC = 27.11.2026 00:30 в Бишкеке
        var clock = new BusinessClock(Clock.fixed(Instant.parse("2026-11-26T18:30:00Z"), ZoneOffset.UTC));
        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 11, 27));
    }

    @Test
    void justBeforeMidnightInBishkekIsSameDay() {
        // 26.11.2026 17:59:59 UTC = 26.11.2026 23:59:59 в Бишкеке
        var clock = new BusinessClock(Clock.fixed(Instant.parse("2026-11-26T17:59:59Z"), ZoneOffset.UTC));
        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 11, 26));
    }

    @Test
    void nowIsTheClockInstant() {
        Instant instant = Instant.parse("2026-11-26T10:00:00Z");
        var clock = new BusinessClock(Clock.fixed(instant, ZoneOffset.UTC));
        assertThat(clock.now()).isEqualTo(instant);
    }

    @Test
    void businessDateOfInstant() {
        var clock = new BusinessClock(Clock.systemUTC());
        assertThat(clock.businessDateOf(Instant.parse("2026-12-31T18:00:00Z"))).isEqualTo(LocalDate.of(2027, 1, 1));
    }
}
