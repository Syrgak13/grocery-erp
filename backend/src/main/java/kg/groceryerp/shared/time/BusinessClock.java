package kg.groceryerp.shared.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/**
 * Единственный источник «сейчас» и «сегодня» в бизнес-логике (CLAUDE.md, правило 9).
 * Моменты времени хранятся в UTC, бизнес-дата считается в часовом поясе Asia/Bishkek
 * (UTC+6, без перехода на летнее время). В тестах подставляются фиксированные часы.
 */
@Component
public class BusinessClock {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Bishkek");

    private final Clock clock;

    public BusinessClock(Clock clock) {
        this.clock = clock;
    }

    /**
     * Текущий момент (UTC) с точностью до микросекунды — как {@code timestamptz} в PostgreSQL.
     * Иначе ответ сразу после записи и повтор из БД (идемпотентность) отличались бы в наносекундах.
     */
    public Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    /** Текущая бизнес-дата магазина. */
    public LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** Бизнес-дата для момента времени — например, для колонки {@code business_date} документа. */
    public LocalDate businessDateOf(Instant instant) {
        return LocalDate.ofInstant(instant, BUSINESS_ZONE);
    }
}
