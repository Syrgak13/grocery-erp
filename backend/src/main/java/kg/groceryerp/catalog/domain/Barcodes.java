package kg.groceryerp.catalog.domain;

import java.security.SecureRandom;
import java.util.regex.Pattern;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Штрихкоды товара (FR-033–FR-036). Числовой код из 8, 12 или 13 цифр — это EAN-8, UPC-A или EAN-13,
 * у него проверяется контрольная цифра. Остальные коды (например, «ABC123») — внутренние, принимаются как есть.
 */
public final class Barcodes {

    public static final int MAX_PER_PRODUCT = 10;
    /** Печатные символы ASCII без пробела, 1–32 (как CHECK в V003). */
    public static final Pattern FORMAT = Pattern.compile("^[!-~]{1,32}$");
    private static final Pattern DIGITS = Pattern.compile("^\\d+$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private Barcodes() {
    }

    /** Нормализует и проверяет код; ошибка относится к полю {@code field}. */
    public static String validate(String raw, String field) {
        String barcode = raw == null ? "" : raw.strip();
        if (!FORMAT.matcher(barcode).matches()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_PATTERN, field);
        }
        if (isGtin(barcode) && !hasValidCheckDigit(barcode)) {
            throw BusinessException.forField(ErrorCode.BARCODE_CHECKSUM, field);
        }
        return barcode;
    }

    static boolean isGtin(String barcode) {
        int length = barcode.length();
        return (length == 8 || length == 12 || length == 13) && DIGITS.matcher(barcode).matches();
    }

    /** Контрольная цифра GTIN (EAN-8, UPC-A, EAN-13): веса 3 и 1 справа налево, сумма кратна 10. */
    public static boolean hasValidCheckDigit(String digits) {
        int last = digits.charAt(digits.length() - 1) - '0';
        return checkDigit(digits.substring(0, digits.length() - 1)) == last;
    }

    /** Контрольная цифра для кода без неё. */
    public static int checkDigit(String body) {
        int sum = 0;
        boolean triple = true;
        for (int i = body.length() - 1; i >= 0; i--) {
            int digit = body.charAt(i) - '0';
            sum += triple ? digit * 3 : digit;
            triple = !triple;
        }
        return (10 - sum % 10) % 10;
    }

    /**
     * Внутренний EAN-13 с префиксом «20» (FR-036): диапазон 20–29 GS1 отдаёт для внутреннего
     * использования магазина; «21»–«29» часто заняты весовыми этикетками, поэтому только «20».
     */
    public static String generateInternalEan13() {
        StringBuilder body = new StringBuilder("20");
        for (int i = 0; i < 10; i++) {
            body.append(RANDOM.nextInt(10));
        }
        return body.append(checkDigit(body.toString())).toString();
    }
}
