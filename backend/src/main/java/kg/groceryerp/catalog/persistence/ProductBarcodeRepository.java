package kg.groceryerp.catalog.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.catalog.domain.ProductBarcode;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ProductBarcodeRepository extends Repository<ProductBarcode, Long> {

    ProductBarcode save(ProductBarcode barcode);

    void delete(ProductBarcode barcode);

    void flush();

    @Query("select b from ProductBarcode b where b.storeId = :storeId and b.productId = :productId order by b.id")
    List<ProductBarcode> listForProduct(@Param("storeId") long storeId, @Param("productId") long productId);

    @Query("select b from ProductBarcode b where b.storeId = :storeId and b.productId in :productIds order by b.id")
    List<ProductBarcode> listForProducts(@Param("storeId") long storeId, @Param("productIds") Collection<Long> productIds);

    @Query("select b from ProductBarcode b where b.storeId = :storeId and b.id = :id and b.productId = :productId")
    Optional<ProductBarcode> findForProduct(@Param("storeId") long storeId, @Param("productId") long productId,
                                            @Param("id") long id);

    /** Активный товар, у которого уже есть этот штрихкод (FR-034). */
    @Query("select b.productId from ProductBarcode b where b.storeId = :storeId and b.barcode = :barcode and b.productActive")
    Optional<Long> activeOwner(@Param("storeId") long storeId, @Param("barcode") String barcode);

    @Modifying(flushAutomatically = true)
    @Query("update ProductBarcode b set b.productActive = :active where b.storeId = :storeId and b.productId = :productId")
    int setProductActive(@Param("storeId") long storeId, @Param("productId") long productId, @Param("active") boolean active);
}
