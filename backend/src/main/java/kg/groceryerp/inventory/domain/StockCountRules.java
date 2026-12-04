package kg.groceryerp.inventory.domain;

import java.math.BigDecimal;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/** Проверки строки при проведении инвентаризации (FR-083, FR-084). Чистые функции, без базы. */
public final class StockCountRules {

    private StockCountRules() {
    }

    /** AC-ADJ-02: при расхождении нужна причина; для OTHER — комментарий не короче 3 символов. */
    public static void requireReason(BigDecimal diff, AdjustmentReason reason, String comment, String fieldPrefix,
                                     long productId) {
        if (diff.signum() == 0) {
            return;
        }
        if (reason == null) {
            throw BusinessException.forField(ErrorCode.REASON_REQUIRED, fieldPrefix + "reason",
                    Map.of("productId", productId));
        }
        if (reason.requiresComment() && (comment == null || comment.strip().length() < WriteOffRules.MIN_COMMENT)) {
            throw BusinessException.forField(ErrorCode.COMMENT_REQUIRED, fieldPrefix + "comment",
                    Map.of("min", WriteOffRules.MIN_COMMENT, "productId", productId));
        }
    }

    /**
     * AC-ADJ-03: себестоимость излишка — текущая средняя; если её нет (товар не поступал), цену вводит OWNER,
     * иначе COST_REQUIRED.
     */
    public static BigDecimal surplusUnitCost(BigDecimal avgCost, BigDecimal ownerUnitCost, String fieldPrefix,
                                             long productId) {
        if (avgCost != null) {
            return avgCost;
        }
        if (ownerUnitCost == null) {
            throw BusinessException.forField(ErrorCode.COST_REQUIRED, fieldPrefix + "unitCost",
                    Map.of("productId", productId));
        }
        return ownerUnitCost;
    }
}
