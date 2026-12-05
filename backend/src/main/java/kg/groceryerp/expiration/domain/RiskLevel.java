package kg.groceryerp.expiration.domain;

/** Уровень риска партии (BR-165); порядок — от самого срочного. */
public enum RiskLevel {
    EXPIRED, CRITICAL, HIGH, MEDIUM, LOW
}
