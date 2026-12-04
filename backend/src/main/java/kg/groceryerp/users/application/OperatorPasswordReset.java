package kg.groceryerp.users.application;

import java.util.Map;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.users.domain.Logins;
import kg.groceryerp.users.domain.TemporaryPasswords;
import kg.groceryerp.users.domain.UserAccount;
import kg.groceryerp.users.persistence.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сброс пароля OWNER оператором системы (FR-008, D-011, API.md §5.13). Это не HTTP-маршрут, а команда
 * в контейнере backend, поэтому у неё нет поверхности атаки из интернета:
 * <pre>docker compose run --rm backend --operator.reset-owner-password=&lt;login&gt;</pre>
 * (аргумент дописывается к ENTRYPOINT образа; веб-сервер в этом режиме не запускается).
 */
@Service
public class OperatorPasswordReset {

    private final UserAccountRepository users;
    private final UserAccountService accounts;
    private final PasswordEncoder encoder;
    private final TemporaryPasswords temporaryPasswords;
    private final AuditLog audit;
    private final BusinessClock clock;

    public OperatorPasswordReset(UserAccountRepository users, UserAccountService accounts, PasswordEncoder encoder,
                                 TemporaryPasswords temporaryPasswords, AuditLog audit, BusinessClock clock) {
        this.users = users;
        this.accounts = accounts;
        this.encoder = encoder;
        this.temporaryPasswords = temporaryPasswords;
        this.audit = audit;
        this.clock = clock;
    }

    /** @return временный пароль, который оператор передаёт владельцу; при входе его нужно сменить */
    @Transactional
    public String resetOwnerPassword(String login) {
        UserAccount owner = users.findByLoginForOperator(Logins.normalize(login))
                .filter(user -> user.getRole() == Role.OWNER)
                .orElseThrow(() -> new IllegalArgumentException("No OWNER with login " + Logins.normalize(login)));
        String temporary = temporaryPasswords.generate();
        owner.changePassword(encoder.encode(temporary), true, clock.now(), null);
        users.saveAndFlush(owner);
        audit.record(AuditEvent.of(owner.getStoreId(), null, AuditEventTypes.PASSWORD_RESET)
                .entity("user", owner.getId())
                .change(null, Map.of("by", "OPERATOR")));
        accounts.sessionsRevoked(owner);
        return temporary;
    }
}
