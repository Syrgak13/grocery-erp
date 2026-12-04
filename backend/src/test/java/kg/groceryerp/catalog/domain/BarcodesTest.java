package kg.groceryerp.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kg.groceryerp.shared.error.BusinessException;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BarcodesTest {

    @ParameterizedTest
    @ValueSource(strings = {"4870001234560", "96385074", "036000291452", "4600682000501"})
    void acceptsValidGtin(String code) {
        assertThat(Barcodes.validate(code, "barcode")).isEqualTo(code);
    }

    @Test
    void AC_CATBC_02_wrongCheckDigitIsRejectedButNonNumericCodeIsInternal() {
        assertThatThrownBy(() -> Barcodes.validate("4870001234565", "barcode"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code().name()).isEqualTo("BARCODE_CHECKSUM");
                    assertThat(e.field()).isEqualTo("barcode");
                });
        assertThat(Barcodes.validate(" ABC123 ", "barcode")).isEqualTo("ABC123");
        // 10 цифр — не EAN/UPC: внутренний код, контрольная цифра не проверяется
        assertThat(Barcodes.validate("1234567890", "barcode")).isEqualTo("1234567890");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "с пробелом", "кириллица", "123456789012345678901234567890123"})
    void rejectsMalformedCodes(String code) {
        assertThatThrownBy(() -> Barcodes.validate(code, "barcode"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code().name()).isEqualTo("VALIDATION_PATTERN"));
    }

    @RepeatedTest(50)
    void AC_CATBC_07_generatedInternalCodeIsValidEan13WithPrefix20() {
        String code = Barcodes.generateInternalEan13();
        assertThat(code).hasSize(13).startsWith("20").containsOnlyDigits();
        assertThat(Barcodes.hasValidCheckDigit(code)).isTrue();
    }
}
