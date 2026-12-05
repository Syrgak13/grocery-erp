package kg.groceryerp.shared.audit;

/** Типы событий журнала (DATABASE §3.11). Новые типы добавляются вместе с функциями. */
public final class AuditEventTypes {

    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String LOGIN_LOCKED = "LOGIN_LOCKED";
    public static final String LOGOUT = "LOGOUT";
    public static final String LOGOUT_ALL = "LOGOUT_ALL";
    public static final String AUTH_REFRESH_REUSED = "AUTH_REFRESH_REUSED";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";
    public static final String STORE_REGISTERED = "STORE_REGISTERED";
    public static final String STORE_SETTINGS_CHANGED = "STORE_SETTINGS_CHANGED";
    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String USER_STATUS_CHANGED = "USER_STATUS_CHANGED";
    public static final String PERMISSION_CHANGED = "PERMISSION_CHANGED";
    public static final String ACCESS_DENIED = "ACCESS_DENIED";
    public static final String PRODUCT_CREATED = "PRODUCT_CREATED";
    public static final String PRODUCT_UPDATED = "PRODUCT_UPDATED";
    public static final String PRODUCT_STATUS_CHANGED = "PRODUCT_STATUS_CHANGED";
    public static final String PRICE_CHANGED = "PRICE_CHANGED";
    public static final String BARCODE_ADDED = "BARCODE_ADDED";
    public static final String BARCODE_REMOVED = "BARCODE_REMOVED";
    public static final String CATEGORY_CHANGED = "CATEGORY_CHANGED";
    public static final String SUPPLIER_CHANGED = "SUPPLIER_CHANGED";
    public static final String PURCHASE_POSTED = "PURCHASE_POSTED";
    public static final String DOCUMENT_CANCELLED = "DOCUMENT_CANCELLED";
    public static final String WRITE_OFF_POSTED = "WRITE_OFF_POSTED";
    public static final String STOCK_COUNT_POSTED = "STOCK_COUNT_POSTED";
    public static final String STOCK_ADJUSTED = "STOCK_ADJUSTED";
    public static final String BATCH_BLOCKED = "BATCH_BLOCKED";
    public static final String BATCH_UNBLOCKED = "BATCH_UNBLOCKED";
    public static final String BATCH_MARKDOWN_SET = "BATCH_MARKDOWN_SET";
    public static final String BATCH_MARKDOWN_CLEARED = "BATCH_MARKDOWN_CLEARED";
    public static final String SALE_POSTED = "SALE_POSTED";
    public static final String RETURN_POSTED = "RETURN_POSTED";
    public static final String EXPIRY_ACTION_DONE = "EXPIRY_ACTION_DONE";
    public static final String PURCHASE_ORDER_CHANGED = "PURCHASE_ORDER_CHANGED";
    public static final String PURCHASE_PAYMENT_CHANGED = "PURCHASE_PAYMENT_CHANGED";
    public static final String RECURRING_EXPENSE_CHANGED = "RECURRING_EXPENSE_CHANGED";
    public static final String EXPENSE_CHANGED = "EXPENSE_CHANGED";
    public static final String EXPENSE_CATEGORY_CHANGED = "EXPENSE_CATEGORY_CHANGED";
    public static final String PRODUCTS_IMPORTED = "PRODUCTS_IMPORTED";

    /** Все известные типы — для проверки фильтра журнала (FR-212). */
    public static final java.util.Set<String> ALL = java.util.Arrays.stream(AuditEventTypes.class.getFields())
            .filter(f -> f.getType() == String.class)
            .map(f -> {
                try {
                    return (String) f.get(null);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            })
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private AuditEventTypes() {
    }
}
