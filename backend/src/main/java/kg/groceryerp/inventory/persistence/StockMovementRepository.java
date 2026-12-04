package kg.groceryerp.inventory.persistence;

import java.util.Collection;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Журнал движений: только добавление и чтение. Каждый метод принимает {@code storeId}. */
public interface StockMovementRepository extends Repository<StockMovement, Long> {

    StockMovement save(StockMovement movement);

    /** Есть ли у партий движения, кроме указанного типа (сторно приёмки, BR-192). */
    @Query("""
            select count(m) > 0 from StockMovement m
            where m.storeId = :storeId and m.batchId in :batchIds and m.type <> :type""")
    boolean anyOtherThan(@Param("storeId") long storeId, @Param("batchIds") Collection<Long> batchIds,
                         @Param("type") MovementType type);

    @Query("""
            select m from StockMovement m where m.storeId = :storeId
              and (:productId is null or m.productId = :productId)
              and (:batchId is null or m.batchId = :batchId)
            order by m.createdAt desc, m.id desc""")
    Page<StockMovement> search(@Param("storeId") long storeId, @Param("productId") Long productId,
                               @Param("batchId") Long batchId, Pageable pageable);
}
