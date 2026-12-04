package kg.groceryerp.sales.domain;

import java.math.BigDecimal;

/** Число чеков и их сумма. */
public record SaleSummary(long count, BigDecimal total) {
}
