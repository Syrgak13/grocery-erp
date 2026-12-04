package kg.groceryerp.catalog.web;

import kg.groceryerp.catalog.domain.Category;
import kg.groceryerp.catalog.domain.ProductBarcode;

/** Части ответа о товаре. */
final class ProductParts {

    record CategoryRef(long id, String name) {
        static CategoryRef of(Category category) {
            return category == null ? null : new CategoryRef(category.getId(), category.getName());
        }
    }

    record BarcodeView(long id, String barcode) {
        static BarcodeView of(ProductBarcode barcode) {
            return new BarcodeView(barcode.getId(), barcode.getBarcode());
        }
    }

    private ProductParts() {
    }
}
