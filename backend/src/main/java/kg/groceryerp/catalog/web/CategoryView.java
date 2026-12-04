package kg.groceryerp.catalog.web;

import kg.groceryerp.catalog.domain.Category;

/** Категория в дереве (FR-031); {@code parentId} — null у корневой. */
public record CategoryView(long id, Long parentId, String name, long version) {

    static CategoryView of(Category category) {
        return new CategoryView(category.getId(), category.getParentId(), category.getName(), category.getVersion());
    }
}
