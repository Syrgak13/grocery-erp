package kg.groceryerp.users.persistence;

import java.util.Collection;
import java.util.List;
import kg.groceryerp.users.domain.UserPermissionGrant;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface UserPermissionRepository extends Repository<UserPermissionGrant, UserPermissionGrant.Key> {

    UserPermissionGrant save(UserPermissionGrant grant);

    @Query("select g from UserPermissionGrant g where g.storeId = :storeId and g.userId = :userId")
    List<UserPermissionGrant> findForUser(@Param("storeId") long storeId, @Param("userId") long userId);

    @Query("select g from UserPermissionGrant g where g.storeId = :storeId and g.userId in :userIds")
    List<UserPermissionGrant> findForUsers(@Param("storeId") long storeId, @Param("userIds") Collection<Long> userIds);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from UserPermissionGrant g where g.storeId = :storeId and g.userId = :userId and g.permission in :permissions")
    int revoke(@Param("storeId") long storeId, @Param("userId") long userId,
               @Param("permissions") Collection<String> permissions);
}
