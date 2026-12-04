package kg.groceryerp.purchases.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Проверки сроков и цены при проведении (FR-055, BR-024, BR-193, D-057). Ошибки останавливают проведение;
 * предупреждения требуют подтверждения флагом.
 */
public final class ReceiptChecks {

    public static final String EXPIRY_SUSPICIOUS = "EXPIRY_SUSPICIOUS";
    public static final String ZERO_COST = "ZERO_COST";
    /** Без срока годности по умолчанию «подозрительно долгий» — дальше трёх лет (D-057). */
    static final int MAX_YEARS_WITHOUT_DEFAULT = 3;

    public record Warning(int line, String code) {
    }

    private ReceiptChecks() {
    }

    /** Срок обязателен для товаров с учётом сроков и запрещён без него (FR-055, FR-067). */
    public static void requireExpiryRule(boolean trackExpiry, LocalDate expiryDate, String field) {
        if (trackExpiry && expiryDate == null) {
            throw BusinessException.forField(ErrorCode.EXPIRY_REQUIRED, field);
        }
        if (!trackExpiry && expiryDate != null) {
            throw BusinessException.forField(ErrorCode.EXPIRY_NOT_ALLOWED, field);
        }
    }

    /** Истёкший на дату приёмки товар не принимается (BR-024, AC-PUR-03). */
    public static void rejectExpired(LocalDate expiryDate, LocalDate businessDate, String field) {
        if (expiryDate != null && expiryDate.isBefore(businessDate)) {
            throw BusinessException.forField(ErrorCode.EXPIRED_ON_RECEIPT, field);
        }
    }

    /**
     * D-057: срок дальше «дата приёмки + 2 × срок по умолчанию» (или дальше 3 лет, если срока по умолчанию нет)
     * подозрителен — возможно, опечатка в годе.
     */
    public static boolean isSuspicious(LocalDate expiryDate, Integer shelfLifeDays, LocalDate businessDate) {
        if (expiryDate == null) {
            return false;
        }
        LocalDate limit = shelfLifeDays == null
                ? businessDate.plusYears(MAX_YEARS_WITHOUT_DEFAULT)
                : businessDate.plusDays(2L * shelfLifeDays);
        return expiryDate.isAfter(limit);
    }

    /** Предупреждения без подтверждения → 422 CONFIRMATION_REQUIRED со списком (API.md §5.5). */
    public static void requireConfirmations(List<Warning> warnings, boolean confirmZeroCost, boolean confirmSuspiciousExpiry) {
        List<Map<String, Object>> open = new ArrayList<>();
        for (Warning warning : warnings) {
            boolean confirmed = warning.code().equals(ZERO_COST) ? confirmZeroCost : confirmSuspiciousExpiry;
            if (!confirmed) {
                open.add(Map.of("line", warning.line(), "code", warning.code()));
            }
        }
        if (!open.isEmpty()) {
            throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, Map.of("warnings", open));
        }
    }

    public static boolean isZeroCost(BigDecimal unitCost) {
        return unitCost.signum() == 0;
    }
}
