package kg.groceryerp.catalog.api;

/**
 * Данные товара, нужные документам склада, закупок и кассы; {@code unit} — код PCS/KG/L,
 * {@code retailPrice} — текущая розничная цена (2 знака).
 */
public record ProductSnapshot(long id, int code, String name, String unit, boolean trackExpiry, Integer shelfLifeDays,
                              boolean active, java.math.BigDecimal retailPrice) {
}
