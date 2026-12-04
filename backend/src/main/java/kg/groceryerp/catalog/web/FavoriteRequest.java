package kg.groceryerp.catalog.web;

/** Избранное кассы (D-046): {@code sortOrder} — место кнопки 1–24 или {@code null} (в конце, по названию). */
public record FavoriteRequest(Boolean favorite, Integer sortOrder) {
}
