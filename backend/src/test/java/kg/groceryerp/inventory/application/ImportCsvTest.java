package kg.groceryerp.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Разбор CSV импорта (FR-027, D-058): BOM, «;» и «,», кавычки, CRLF, не-UTF-8. */
class ImportCsvTest {

    @Test
    void semicolonWithBomQuotesAndCrlf() {
        String text = "﻿Название;Цена продажи\r\n\"Молоко 3,2%; 1 л\";95,00\r\n\"Сок \"\"Яблоко\"\"\";120\r\n";
        var rows = ImportCsv.parse(text.getBytes(StandardCharsets.UTF_8));
        assertThat(rows).containsExactly(List.of("Название", "Цена продажи"), List.of("Молоко 3,2%; 1 л", "95,00"),
                List.of("Сок \"Яблоко\"", "120"));
    }

    @Test
    void commaDelimiterAndEmptyCellsAndBlankLines() {
        var rows = ImportCsv.parse("name,unit,price\nВода,,40\n\nХлеб,шт,30".getBytes(StandardCharsets.UTF_8));
        assertThat(rows).containsExactly(List.of("name", "unit", "price"), List.of("Вода", "", "40"), List.of(),
                List.of("Хлеб", "шт", "30"));
    }

    @Test
    void notUtf8IsRejected() {
        byte[] cp1251 = {(byte) 0xcd, (byte) 0xe0, (byte) 0xe7, (byte) 0xe2};
        assertThat(ImportCsv.parse(cp1251)).isNull();
    }

    @Test
    void templateParsesBackToTenColumns() {
        var rows = ImportCsv.parse(ProductImportJob.template().getBytes(StandardCharsets.UTF_8));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).hasSize(ProductImportJob.COLUMNS.size());
        assertThat(rows.get(1)).hasSize(ProductImportJob.COLUMNS.size());
    }
}
