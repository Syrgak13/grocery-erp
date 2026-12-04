package kg.groceryerp.reporting.export;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV для Excel с русской локалью (FR-155, D-060): UTF-8 с BOM, разделитель «;», десятичная запятая. Первая
 * строка — пометка об управленческом характере (FR-157), вторая — период. Текстовые ячейки, начинающиеся с
 * {@code = + - @}, получают апостроф, чтобы Excel не принял их за формулу (CSV injection).
 */
public final class CsvTable {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final List<String> lines = new ArrayList<>();

    public CsvTable(String disclaimer, String title, LocalDate from, LocalDate to) {
        lines.add(text(disclaimer));
        lines.add(text(title + ". Период: " + date(from) + " – " + date(to)));
    }

    /** Строка из уже подготовленных ячеек: текст — через {@link #text}, числа — через {@link #money}. */
    public CsvTable row(String... cells) {
        lines.add(String.join(";", cells));
        return this;
    }

    public CsvTable header(String... names) {
        String[] cells = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            cells[i] = text(names[i]);
        }
        return row(cells);
    }

    public CsvTable blank() {
        lines.add("");
        return this;
    }

    public byte[] bytes() {
        byte[] body = (String.join("\r\n", lines) + "\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[BOM.length + body.length];
        System.arraycopy(BOM, 0, result, 0, BOM.length);
        System.arraycopy(body, 0, result, BOM.length, body.length);
        return result;
    }

    /** Текстовая ячейка: кавычки по RFC 4180 и защита от формул. */
    public static String text(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        if (safe.contains(";") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    /** Деньги и проценты: 2 знака, десятичная запятая; {@code null} — пустая ячейка. */
    public static String money(BigDecimal value) {
        return value == null ? "" : value.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    public static String qty(BigDecimal value) {
        return value == null ? "" : value.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                .replace('.', ',');
    }

    public static String date(LocalDate value) {
        return value.format(DATE);
    }
}
