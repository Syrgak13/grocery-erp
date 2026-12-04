package kg.groceryerp.catalog.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.catalog.domain.Product;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Каждый метод принимает {@code storeId}: чужой товар просто не находится → 404 (BR-122). */
public interface ProductRepository extends Repository<Product, Long> {

    Product saveAndFlush(Product product);

    @Query("select p from Product p where p.storeId = :storeId and p.id = :id")
    Optional<Product> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select p from Product p where p.storeId = :storeId and p.id in :ids")
    List<Product> findAllInStore(@Param("storeId") long storeId, @Param("ids") Collection<Long> ids);

    @Query("select coalesce(max(p.code), 0) from Product p where p.storeId = :storeId")
    int maxCode(@Param("storeId") long storeId);

    @Query("select p from Product p where p.storeId = :storeId and p.code = :code")
    Optional<Product> findByCode(@Param("storeId") long storeId, @Param("code") int code);

    @Query("select count(p) > 0 from Product p where p.storeId = :storeId and p.active and p.categoryId in :categoryIds")
    boolean anyActiveInCategories(@Param("storeId") long storeId, @Param("categoryIds") Collection<Long> categoryIds);

    /** Массовое обновление JPQL не меняет version (AC-CAT-07). */
    @Modifying
    @Query("update Product p set p.hasMovements = true where p.storeId = :storeId and p.id = :id")
    int markHasMovements(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select p.id from Product p where p.storeId = :storeId and p.active order by p.id")
    List<Long> activeIds(@Param("storeId") long storeId);

    @Query("select p.id from Product p where p.storeId = :storeId and p.active and p.categoryId in :categoryIds order by p.id")
    List<Long> activeIdsInCategories(@Param("storeId") long storeId,
                                     @Param("categoryIds") java.util.Collection<Long> categoryIds);

    /** Избранное кассы (D-046): действующие товары по порядку кнопок, затем по названию. */
    @Query("""
            select p from Product p where p.storeId = :storeId and p.active and p.posFavorite
            order by p.posSortOrder asc nulls last, p.name""")
    List<Product> favorites(@Param("storeId") long storeId);

    @Query("select count(p) from Product p where p.storeId = :storeId and p.active and p.posFavorite and p.id <> :exceptId")
    long countFavoritesExcept(@Param("storeId") long storeId, @Param("exceptId") long exceptId);

    /** Отметка избранного не меняет version товара: форма товара не получает ложный конфликт. */
    @Modifying(clearAutomatically = true)
    @Query("update Product p set p.posFavorite = :favorite, p.posSortOrder = :sortOrder where p.storeId = :storeId and p.id = :id")
    int setFavorite(@Param("storeId") long storeId, @Param("id") long id, @Param("favorite") boolean favorite,
                    @Param("sortOrder") Short sortOrder);

    /** Пары (id товара, id категории) для отчётов; категория может быть {@code null}. */
    @Query("select p.id, p.categoryId from Product p where p.storeId = :storeId")
    List<Object[]> categoryIds(@Param("storeId") long storeId);
}
