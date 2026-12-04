package kg.groceryerp.users.application;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.PrincipalCache;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.users.domain.PasswordPolicy;
import kg.groceryerp.users.domain.TemporaryPasswords;
import kg.groceryerp.users.domain.UserAccount;
import kg.groceryerp.users.domain.UserPermissionGrant;
import kg.groceryerp.users.persistence.UserAccountRepository;
import kg.groceryerp.users.persistence.UserPermissionRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Управление сотрудниками владельцем (FR-013–FR-018). Все методы ищут пользователя в пределах
 * {@code storeId} вошедшего: чужой или несуществующий id → 404 (BR-122).
 * Проверки лимита (FR-016) и «последнего OWNER» (FR-018) идут под блокировкой строки магазина,
 * чтобы два параллельных запроса не обошли правило.
 */
@Service
public class StaffService {

    private final UserAccountRepository users;
    private final UserPermissionRepository permissions;
    private final UserAccountService accounts;
    private final StoreDirectory stores;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final TemporaryPasswords temporaryPasswords;
    private final UsersProperties properties;
    private final PrincipalCache principals;
    private final AuditLog audit;
    private final BusinessClock clock;

    public StaffService(UserAccountRepository users, UserPermissionRepository permissions, UserAccountService accounts,
                        StoreDirectory stores, PasswordEncoder encoder, PasswordPolicy policy,
                        TemporaryPasswords temporaryPasswords, UsersProperties properties, PrincipalCache principals,
                        AuditLog audit, BusinessClock clock) {
        this.users = users;
        this.permissions = permissions;
        this.accounts = accounts;
        this.stores = stores;
        this.encoder = encoder;
        this.policy = policy;
        this.temporaryPasswords = temporaryPasswords;
        this.properties = properties;
        this.principals = principals;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public StaffList list(CurrentUser owner) {
        List<UserAccount> all = users.listInStore(owner.storeId());
        Map<Long, Set<Permission>> granted = grantedPermissions(owner.storeId(), all);
        List<StaffMember> items = all.stream().map(user -> toMember(user, granted)).toList();
        return new StaffList(items, all.stream().filter(UserAccount::isActive).count(), properties.maxActivePerStore());
    }

    @Transactional(readOnly = true)
    public StaffMember get(CurrentUser owner, long userId) {
        return toMember(find(owner, userId));
    }

    /** Новый STAFF с временным паролем от владельца (FR-013); права выключены (FR-015, AC-STORE-01). */
    @Transactional
    public StaffMember create(CurrentUser owner, String fullName, String login, String temporaryPassword) {
        policy.check(temporaryPassword, login, "temporaryPassword");
        stores.lockStore(owner.storeId());
        requireFreeSlot(owner.storeId());
        UserAccount user = accounts.insert(UserAccount.create(owner.storeId(), Role.STAFF, login, fullName,
                encoder.encode(temporaryPassword), true, owner.userId(), clock.now()));
        audit.record(event(owner, AuditEventTypes.USER_CREATED, user)
                .change(null, Map.of("login", user.getLogin(), "fullName", user.getFullName(), "role", Role.STAFF.name())));
        return toMember(user);
    }

    @Transactional
    public StaffMember rename(CurrentUser owner, long userId, String fullName) {
        UserAccount user = find(owner, userId);
        String before = user.getFullName();
        user.rename(fullName, clock.now(), owner.userId());
        if (!before.equals(user.getFullName())) {
            audit.record(event(owner, AuditEventTypes.USER_UPDATED, user)
                    .change(Map.of("fullName", before), Map.of("fullName", user.getFullName())));
        }
        return toMember(users.saveAndFlush(user));
    }

    /** Деактивация (FR-014): сеансы завершаются сразу (FR-006); последнего OWNER отключить нельзя (FR-018). */
    @Transactional
    public StaffMember deactivate(CurrentUser owner, long userId) {
        UserAccount user = find(owner, userId);
        if (!user.isActive()) {
            return toMember(user);
        }
        stores.lockStore(owner.storeId());
        if (user.getRole() == Role.OWNER && users.countActiveWithRole(owner.storeId(), Role.OWNER) <= 1) {
            throw new BusinessException(ErrorCode.LAST_OWNER);
        }
        user.deactivate(clock.now(), owner.userId());
        users.saveAndFlush(user);
        audit.record(event(owner, AuditEventTypes.USER_STATUS_CHANGED, user)
                .change(Map.of("active", true), Map.of("active", false)));
        accounts.sessionsRevoked(user);
        return toMember(user);
    }

    @Transactional
    public StaffMember activate(CurrentUser owner, long userId) {
        UserAccount user = find(owner, userId);
        if (user.isActive()) {
            return toMember(user);
        }
        stores.lockStore(owner.storeId());
        requireFreeSlot(owner.storeId());
        user.activate(clock.now(), owner.userId());
        users.saveAndFlush(user);
        principals.evict(user.getId());
        audit.record(event(owner, AuditEventTypes.USER_STATUS_CHANGED, user)
                .change(Map.of("active", false), Map.of("active", true)));
        return toMember(user);
    }

    /**
     * Сброс пароля STAFF (FR-008): сервер создаёт временный пароль, показывает его один раз,
     * сеансы сотрудника завершаются. Пароль OWNER сбрасывает только оператор (D-011).
     */
    @Transactional
    public String resetPassword(CurrentUser owner, long userId) {
        UserAccount user = find(owner, userId);
        if (user.getRole() != Role.STAFF) {
            throw new BusinessException(ErrorCode.USER_NOT_STAFF);
        }
        String temporary = temporaryPasswords.generate();
        user.changePassword(encoder.encode(temporary), true, clock.now(), owner.userId());
        users.saveAndFlush(user);
        audit.record(event(owner, AuditEventTypes.PASSWORD_RESET, user));
        accounts.sessionsRevoked(user);
        return temporary;
    }

    /**
     * Делегированные права STAFF (FR-015, BR-212): заменяют прежний набор. Права не хранятся в токене,
     * поэтому достаточно сбросить кэш — следующий запрос сотрудника увидит новые права.
     */
    @Transactional
    public StaffMember setPermissions(CurrentUser owner, long userId, Set<Permission> requested) {
        UserAccount user = find(owner, userId);
        if (user.getRole() != Role.STAFF) {
            throw new BusinessException(ErrorCode.USER_NOT_STAFF);
        }
        Set<Permission> before = accounts.permissionsOf(user);
        Set<Permission> after = requested.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(requested);
        Set<String> toRevoke = before.stream().filter(p -> !after.contains(p)).map(Permission::code)
                .collect(Collectors.toSet());
        if (!toRevoke.isEmpty()) {
            permissions.revoke(owner.storeId(), user.getId(), toRevoke);
        }
        after.stream().filter(p -> !before.contains(p)).forEach(p -> permissions.save(
                new UserPermissionGrant(owner.storeId(), user.getId(), p.code(), owner.userId(), clock.now())));
        if (!before.equals(after)) {
            audit.record(event(owner, AuditEventTypes.PERMISSION_CHANGED, user)
                    .change(Map.of("permissions", codes(before)), Map.of("permissions", codes(after))));
            principals.evict(user.getId());
        }
        return toMember(user);
    }

    private void requireFreeSlot(long storeId) {
        if (users.countActive(storeId) >= properties.maxActivePerStore()) {
            throw new BusinessException(ErrorCode.USER_LIMIT_REACHED, Map.of("limit", properties.maxActivePerStore()));
        }
    }

    private UserAccount find(CurrentUser owner, long userId) {
        return users.findInStore(owner.storeId(), userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private StaffMember toMember(UserAccount user) {
        return toMember(user, Map.of(user.getId(), accounts.permissionsOf(user)));
    }

    private static StaffMember toMember(UserAccount user, Map<Long, Set<Permission>> granted) {
        Set<Permission> userPermissions = user.getRole() == Role.OWNER
                ? EnumSet.allOf(Permission.class)
                : granted.getOrDefault(user.getId(), Set.of());
        return new StaffMember(user.getId(), user.getFullName(), user.getLogin(), user.getRole(), user.isActive(),
                userPermissions, user.getLastLoginAt(), user.isMustChangePassword(), user.getCreatedAt());
    }

    private Map<Long, Set<Permission>> grantedPermissions(long storeId, List<UserAccount> all) {
        List<Long> ids = all.stream().map(UserAccount::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return permissions.findForUsers(storeId, ids).stream().collect(Collectors.groupingBy(
                UserPermissionGrant::getUserId,
                Collectors.mapping(grant -> Permission.fromCode(grant.getPermission()),
                        Collectors.toCollection(() -> EnumSet.noneOf(Permission.class)))));
    }

    private static List<String> codes(Set<Permission> set) {
        return set.stream().map(Permission::code).collect(Collectors.toCollection(TreeSet::new)).stream().toList();
    }

    private static AuditEvent event(CurrentUser owner, String type, UserAccount user) {
        return AuditEvent.of(owner.storeId(), owner.userId(), type).entity("user", user.getId());
    }
}
