package kg.groceryerp.auth.web;

import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.users.api.UserAccounts;
import kg.groceryerp.users.api.UserProfile;
import org.springframework.stereotype.Component;

/** Собирает {@link MeResponse} из профиля пользователя, магазина и бизнес-даты. */
@Component
class MeAssembler {

    private static final String CURRENCY = "KGS";
    private static final String TIME_ZONE = "Asia/Bishkek";

    private final UserAccounts users;
    private final StoreDirectory stores;
    private final BusinessClock clock;

    MeAssembler(UserAccounts users, StoreDirectory stores, BusinessClock clock) {
        this.users = users;
        this.stores = stores;
        this.clock = clock;
    }

    MeResponse me(long storeId, long userId) {
        UserProfile profile = users.profile(storeId, userId);
        return new MeResponse(profile.id(), profile.login(), profile.fullName(), profile.role(),
                profile.permissions().stream().sorted().toList(), profile.mustChangePassword(),
                new MeResponse.StoreRef(storeId, stores.storeName(storeId), CURRENCY, TIME_ZONE),
                clock.today());
    }
}
