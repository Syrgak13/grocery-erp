package kg.groceryerp.catalog.api;

/** Данные товара, нужные документам склада и закупок; {@code unit} — код PCS/KG/L. */
public record ProductSnapshot(long id, int code, String name, String unit, boolean trackExpiry, Integer shelfLifeDays,
                              boolean active) {
}
