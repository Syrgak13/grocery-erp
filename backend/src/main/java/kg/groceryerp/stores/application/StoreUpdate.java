package kg.groceryerp.stores.application;

import kg.groceryerp.stores.domain.StoreSettingsValues;

/** Изменение магазина владельцем: контакты, настройки и версия, которую видел клиент. */
public record StoreUpdate(String name, String address, String phone, StoreSettingsValues settings, long version) {
}
