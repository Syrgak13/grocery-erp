package kg.groceryerp.catalog.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.catalog.domain.Product;
import kg.groceryerp.catalog.domain.ProductSortField;
import org.springframework.stereotype.Repository;

/**
 * Поиск товаров (FR-024, FR-038): название без учёта регистра и «ё», точный внутренний код или штрихкод,
 * фильтры. Сортировка — только из белого списка (API.md §1.1), поэтому строка JPQL не зависит от ввода.
 */
@Repository
public class ProductSearch {

    private static String path(ProductSortField field) {
        return switch (field) {
            case NAME -> "p.searchName";
            case CODE -> "p.code";
            case RETAIL_PRICE -> "p.retailPrice";
        };
    }

    public record Criteria(long storeId, String normalizedQuery, String rawQuery, Integer exactCode, List<Long> categoryIds,
                           java.util.Set<Long> excludeIds,
                           Boolean active, Boolean trackExpiry, ProductSortField sort, boolean ascending, int page, int size) {
    }

    public record Result(List<Product> items, long total) {
    }

    private final EntityManager entityManager;

    public ProductSearch(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Result search(Criteria criteria) {
        StringBuilder where = new StringBuilder(" from Product p where p.storeId = :storeId");
        Map<String, Object> params = new HashMap<>();
        params.put("storeId", criteria.storeId());
        if (criteria.normalizedQuery() != null) {
            where.append(" and (p.searchName like :pattern escape '!'")
                    .append(" or exists (select 1 from ProductBarcode b where b.storeId = p.storeId")
                    .append(" and b.productId = p.id and b.barcode = :raw)");
            if (criteria.exactCode() != null) {
                where.append(" or p.code = :code");
                params.put("code", criteria.exactCode());
            }
            where.append(")");
            params.put("pattern", "%" + escapeLike(criteria.normalizedQuery()) + "%");
            params.put("raw", criteria.rawQuery());
        }
        if (criteria.categoryIds() != null) {
            where.append(" and p.categoryId in :categoryIds");
            params.put("categoryIds", criteria.categoryIds());
        }
        if (criteria.excludeIds() != null && !criteria.excludeIds().isEmpty()) {
            where.append(" and p.id not in :excludeIds");
            params.put("excludeIds", criteria.excludeIds());
        }
        if (criteria.active() != null) {
            where.append(" and p.active = :active");
            params.put("active", criteria.active());
        }
        if (criteria.trackExpiry() != null) {
            where.append(" and p.trackExpiry = :trackExpiry");
            params.put("trackExpiry", criteria.trackExpiry());
        }
        String direction = criteria.ascending() ? " asc" : " desc";
        TypedQuery<Product> query = entityManager.createQuery(
                "select p" + where + " order by " + path(criteria.sort()) + direction + ", p.id asc", Product.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(p)" + where, Long.class);
        params.forEach((name, value) -> {
            query.setParameter(name, value);
            count.setParameter(name, value);
        });
        List<Product> items = query.setFirstResult(criteria.page() * criteria.size())
                .setMaxResults(criteria.size())
                .getResultList();
        return new Result(items, count.getSingleResult());
    }

    static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
