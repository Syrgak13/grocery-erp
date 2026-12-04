package kg.groceryerp.catalog.persistence;

import java.util.List;
import java.util.Optional;
import kg.groceryerp.catalog.domain.Category;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId} (CLAUDE.md, правило 4). */
public interface CategoryRepository extends Repository<Category, Long> {

    Category saveAndFlush(Category category);

    @Query("select c from Category c where c.storeId = :storeId and c.id = :id")
    Optional<Category> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select c from Category c where c.storeId = :storeId and c.active order by lower(c.name)")
    List<Category> listActive(@Param("storeId") long storeId);

    @Query("select c from Category c where c.storeId = :storeId")
    List<Category> listAll(@Param("storeId") long storeId);

    @Query("select c.id from Category c where c.storeId = :storeId and c.parentId = :parentId and c.active")
    List<Long> activeChildIds(@Param("storeId") long storeId, @Param("parentId") long parentId);

    @Query("""
            select count(c) > 0 from Category c
            where c.storeId = :storeId and c.active and lower(c.name) = lower(:name)
              and coalesce(c.parentId, 0) = coalesce(:parentId, 0) and c.id <> :exceptId""")
    boolean siblingNameTaken(@Param("storeId") long storeId, @Param("parentId") Long parentId,
                             @Param("name") String name, @Param("exceptId") long exceptId);
}
