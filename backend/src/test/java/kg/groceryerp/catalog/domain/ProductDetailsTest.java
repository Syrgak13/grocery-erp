package kg.groceryerp.catalog.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.money.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProductDetailsTest {

    private static ProductDetails withPrice(String price) {
        return new ProductDetails("Молоко 1 л", null, Unit.PCS, Money.parse(price), true, 7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1.00", "1000000.01"})
    void AC_CAT_02_priceOutOfRangeIsRejected(String price) {
        assertThatThrownBy(() -> withPrice(price).validate())
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code().name()).isEqualTo("VALIDATION_PRICE"));
    }

    @Test
    void AC_CAT_02_priceWithThreeDecimalsIsRejectedWhenParsed() {
        assertThatThrownBy(() -> Money.parse("55.123"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code().name()).isEqualTo("VALIDATION_AMOUNT"));
    }

    @Test
    void boundaryPricesAreAccepted() {
        assertThatCode(() -> withPrice("0.01").validate()).doesNotThrowAnyException();
        assertThatCode(() -> withPrice("1000000.00").validate()).doesNotThrowAnyException();
    }

    @Test
    void AC_CAT_01_nameIsRequired() {
        assertThatThrownBy(() -> new ProductDetails("  ", null, Unit.PCS, Money.parse("10.00"), true, null).validate())
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code().name()).isEqualTo("VALIDATION_REQUIRED"));
    }

    @Test
    void shelfLifeNeedsExpiryTracking() {
        assertThatThrownBy(() -> new ProductDetails("Соль", null, Unit.KG, Money.parse("30.00"), false, 30).validate())
                .isInstanceOfSatisfying(BusinessException.class, e -> org.assertj.core.api.Assertions
                        .assertThat(e.code().name()).isEqualTo("SHELF_LIFE_WITHOUT_TRACKING"));
    }
}
