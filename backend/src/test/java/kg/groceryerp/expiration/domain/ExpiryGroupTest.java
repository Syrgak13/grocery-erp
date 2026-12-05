package kg.groceryerp.expiration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExpiryGroupTest {

    private static final RiskRules RULES = new RiskRules(3, 7, 14, 28, false);

    private static ExpiryGroup group(int daysLeft) {
        return ExpiryGroup.of(daysLeft, RULES.sellDays(daysLeft), RULES);
    }

    @Test
    void AC_EXP_01_todayIs26November() {
        assertThat(group(3)).isEqualTo(ExpiryGroup.CRITICAL);   // срок 29.11
        assertThat(group(0)).isEqualTo(ExpiryGroup.TODAY);      // срок 26.11
        assertThat(group(-1)).isEqualTo(ExpiryGroup.EXPIRED);   // срок 25.11
    }

    @Test
    void AC_EXP_02_changedThresholdsMoveBatches() {
        RiskRules changed = new RiskRules(2, 5, 10, 28, false);
        assertThat(ExpiryGroup.of(3, 4, changed)).isEqualTo(ExpiryGroup.HIGH);
        assertThat(ExpiryGroup.of(11, 12, changed)).isNull();
        assertThat(group(7)).isEqualTo(ExpiryGroup.HIGH);
        assertThat(group(14)).isEqualTo(ExpiryGroup.MEDIUM);
        assertThat(group(15)).isNull();
    }

    @Test
    void recommendationsFollowBr166() {
        assertThat(ExpiryAction.recommendedFor(RiskLevel.EXPIRED)).containsExactly(ExpiryAction.WRITE_OFF);
        assertThat(ExpiryAction.recommendedFor(RiskLevel.CRITICAL)).first().isEqualTo(ExpiryAction.MARKDOWN);
        assertThat(ExpiryAction.recommendedFor(RiskLevel.MEDIUM)).containsExactly(ExpiryAction.MOVE_FRONT);
        assertThat(ExpiryAction.recommendedFor(RiskLevel.LOW)).isEmpty();
    }
}
