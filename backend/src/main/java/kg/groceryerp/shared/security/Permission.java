package kg.groceryerp.shared.security;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

/**
 * Делегируемые права STAFF (ROLE_PERMISSIONS.md §1, FR-015). OWNER имеет их всегда.
 * В API и в БД право передаётся кодом: {@code "purchase.receive"}.
 */
public enum Permission {
    PURCHASE_RECEIVE("purchase.receive"),
    STOCK_COUNT("stock.count"),
    STOCK_WRITEOFF("stock.writeoff");

    private final String code;

    Permission(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static Permission fromCode(String code) {
        return Arrays.stream(values())
                .filter(permission -> permission.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown permission: " + code));
    }
}
