package kg.groceryerp.purchases.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Проверенная строка приёмки с вычисленной суммой и снимком товара. */
public record PurchaseLine(long productId, String productName, String unit, BigDecimal quantity, BigDecimal unitCost,
                           BigDecimal lineAmount, LocalDate expiryDate, LocalDate productionDate) {
}
