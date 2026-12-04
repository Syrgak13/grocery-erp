package kg.groceryerp.stores.application;

import kg.groceryerp.stores.domain.Store;
import kg.groceryerp.stores.domain.StoreSettings;

/** Магазин вместе с настройками — то, что показывает {@code GET /store}. */
public record StoreSnapshot(Store store, StoreSettings settings) {
}
