package kg.groceryerp.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** CSV для Excel (FR-155): BOM, «;», десятичная запятая, пометка FR-157 первой строкой, защита от формул. */
class CsvTableTest {

    @Test
    void fileStartsWithBomAndDisclaimerThenPeriod() {
        byte[] bytes = new CsvTable("Пометка", "Отчёт", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
                .header("Товар", "Сумма").row(CsvTable.text("Молоко"), CsvTable.money(new BigDecimal("1234.5"))).bytes();
        assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertThat(text).isEqualTo("Пометка\r\nОтчёт. Период: 01.11.2026 – 30.11.2026\r\nТовар;Сумма\r\nМолоко;1234,50\r\n");
    }

    @Test
    void textIsQuotedAndProtectedFromFormulas() {
        assertThat(CsvTable.text("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(CsvTable.text("+7 700")).isEqualTo("'+7 700");
        assertThat(CsvTable.text("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvTable.text("Сыр; твёрдый")).isEqualTo("\"Сыр; твёрдый\"");
        assertThat(CsvTable.text(null)).isEmpty();
    }

    @Test
    void numbersUseDecimalComma() {
        assertThat(CsvTable.money(new BigDecimal("-100"))).isEqualTo("-100,00");
        assertThat(CsvTable.money(null)).isEmpty();
        assertThat(CsvTable.qty(new BigDecimal("1.500"))).isEqualTo("1,5");
        assertThat(CsvTable.qty(new BigDecimal("7.000"))).isEqualTo("7");
    }
}
