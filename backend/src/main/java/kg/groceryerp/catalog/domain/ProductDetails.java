package kg.groceryerp.catalog.domain;

import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.Money;

/** Редактируемые поля товара; проверки, которые не выразить аннотациями Bean Validation. */
public record ProductDetails(String name, Long categoryId, Unit unit, Money retailPrice, boolean trackExpiry,
                             Integer shelfLifeDays) {

    public ProductDetails {
        name = name == null ? null : name.strip();
    }

    public void validate() {
        if (name == null || name.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "name");
        }
        if (name.length() > 200) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "name");
        }
        ProductPrices.validate(retailPrice);
        if (shelfLifeDays != null) {
            if (!trackExpiry) {
                throw BusinessException.forField(ErrorCode.SHELF_LIFE_WITHOUT_TRACKING, "shelfLifeDays");
            }
            if (shelfLifeDays < 1 || shelfLifeDays > 3650) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "shelfLifeDays");
            }
        }
    }
}
