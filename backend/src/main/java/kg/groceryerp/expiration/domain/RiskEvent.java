package kg.groceryerp.expiration.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Переход партии в CRITICAL или HIGH (BR-167): количество под риском и средняя себестоимость в этот день. */
public record RiskEvent(long batchId, RiskLevel level, BigDecimal riskQty, BigDecimal unitCost, LocalDate eventDate) {
}
