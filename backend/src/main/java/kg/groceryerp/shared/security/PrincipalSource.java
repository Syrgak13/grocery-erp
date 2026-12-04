package kg.groceryerp.shared.security;

import java.util.Optional;

/**
 * Откуда {@code shared} берёт состояние пользователя. Реализует модуль users: так {@code shared}
 * не зависит от бизнес-модулей (ARCHITECTURE §4.3), а таблица {@code app_user} остаётся у владельца.
 */
public interface PrincipalSource {

    Optional<PrincipalData> load(long userId);
}
