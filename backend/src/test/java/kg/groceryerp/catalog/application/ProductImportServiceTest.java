package kg.groceryerp.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;

import kg.groceryerp.catalog.domain.Unit;
import org.junit.jupiter.api.Test;

/** Значения колонок импорта (FR-027): единица, «да/нет», путь категории. */
class ProductImportServiceTest {

    @Test
    void unitsInRussianAndCodes() {
        assertThat(ProductImportService.unit("шт")).isEqualTo(Unit.PCS);
        assertThat(ProductImportService.unit(" КГ ")).isEqualTo(Unit.KG);
        assertThat(ProductImportService.unit("L")).isEqualTo(Unit.L);
        assertThat(ProductImportService.unit("ящик")).isNull();
    }

    @Test
    void yesNo() {
        assertThat(ProductImportService.yesNo("Да")).isTrue();
        assertThat(ProductImportService.yesNo("0")).isFalse();
        assertThat(ProductImportService.yesNo("")).isFalse();
        assertThat(ProductImportService.yesNo("может быть")).isNull();
    }

    @Test
    void categoryPathIsAtMostTwoLevels() {
        assertThat(ProductImportService.categoryPathError("Молочные/Сыры")).isNull();
        assertThat(ProductImportService.categoryPathError(null)).isNull();
        assertThat(ProductImportService.categoryPathError("А/Б/В")).isEqualTo("CATEGORY_DEPTH");
        assertThat(ProductImportService.categoryPathError("А/")).isEqualTo("VALIDATION_RANGE");
    }
}
