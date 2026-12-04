package kg.groceryerp.users.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Делегированное право STAFF (FR-015, таблица {@code user_permission}). */
@Entity
@Table(name = "user_permission")
@IdClass(UserPermissionGrant.Key.class)
public class UserPermissionGrant {

    @Id
    private Long storeId;
    @Id
    private Long userId;
    @Id
    private String permission;

    @Column(nullable = false, updatable = false)
    private Long grantedBy;
    @Column(nullable = false, updatable = false)
    private Instant grantedAt;

    protected UserPermissionGrant() {
    }

    public UserPermissionGrant(long storeId, long userId, String permission, long grantedBy, Instant grantedAt) {
        this.storeId = storeId;
        this.userId = userId;
        this.permission = permission;
        this.grantedBy = grantedBy;
        this.grantedAt = grantedAt;
    }

    public String getPermission() {
        return permission;
    }

    public Long getUserId() {
        return userId;
    }

    public static class Key implements Serializable {
        private Long storeId;
        private Long userId;
        private String permission;

        public Key() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && Objects.equals(storeId, key.storeId)
                    && Objects.equals(userId, key.userId) && Objects.equals(permission, key.permission);
        }

        @Override
        public int hashCode() {
            return Objects.hash(storeId, userId, permission);
        }
    }
}
