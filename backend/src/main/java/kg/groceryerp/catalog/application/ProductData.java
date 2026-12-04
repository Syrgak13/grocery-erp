package kg.groceryerp.catalog.application;

import java.util.List;
import kg.groceryerp.catalog.api.ProductStockView.StockSummary;
import kg.groceryerp.catalog.domain.Category;
import kg.groceryerp.catalog.domain.Product;
import kg.groceryerp.catalog.domain.ProductBarcode;

/** Товар со штрихкодами, категорией и остатком — основа для разных DTO OWNER и STAFF (FR-025). */
public record ProductData(Product product, Category category, List<ProductBarcode> barcodes, StockSummary stock) {
}
