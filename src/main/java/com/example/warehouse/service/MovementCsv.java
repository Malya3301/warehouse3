package com.example.warehouse.service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

final class MovementCsv implements AutoCloseable {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private static final String[] SECTIONS = {"Приход", "Расход", "Итоги"};
    private static final String[] HEADERS = {"Раздел", "Дата и время (МСК)", "№ операции", "Вид операции",
            "Бренд", "Модель / тип аксессуара", "Материал", "Цвета", "Размер", "Штрихкод",
            "Склад", "Ячейка", "Количество", "Стоимость при движении, ₽", "Сумма, ₽",
            "Сотрудник", "Комментарий", "Получатель", "Остаток на начало", "Приход", "Расход",
            "Остаток на конец", "Текущая стоимость за шт., ₽", "Остаток по текущей цене, ₽",
            "Сумма прихода, ₽", "Сумма расхода, ₽"};
    private static final int CATALOG_COLUMNS = 6;

    private final BufferedWriter writer;

    MovementCsv(OutputStream output) throws IOException {
        this(output, HEADERS);
    }

    MovementCsv(OutputStream output, String[] headers) throws IOException {
        writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write('\uFEFF');
        writeRecord(headers);
    }

    void row(int section, Object[] cells) throws IOException {
        Object[] record = new Object[HEADERS.length];
        record[0] = SECTIONS[section];
        if (section == 2) {
            System.arraycopy(cells, 0, record, 4, CATALOG_COLUMNS);
            System.arraycopy(cells, CATALOG_COLUMNS, record, 18, cells.length - CATALOG_COLUMNS);
        } else {
            System.arraycopy(cells, 0, record, 1, cells.length);
        }
        writeRecord(record);
    }

    void writeRecord(Object[] record) throws IOException {
        for (int i = 0; i < record.length; i++) {
            if (i > 0) writer.write(';');
            Object value = record[i];
            if (value instanceof String text) {
                writeText(text);
            } else if (value instanceof LocalDateTime date) {
                writer.write(DATE_TIME.format(date));
            } else if (value instanceof BigDecimal decimal) {
                writer.write(decimal.toPlainString());
            } else if (value != null) {
                writer.write(value.toString());
            }
        }
        writer.write("\r\n");
    }

    private void writeText(String text) throws IOException {
        writer.write('"');
        // Quoting alone does not prevent spreadsheet applications from evaluating imported formulas.
        String leading = text.stripLeading();
        if ((!leading.isEmpty() && "=+-@＝＋－＠".indexOf(leading.charAt(0)) >= 0)
                || text.startsWith("\t") || text.startsWith("\r") || text.startsWith("\n")) {
            writer.write('\'');
        }
        writer.write(text.replace("\"", "\"\""));
        writer.write('"');
    }

    @Override
    public void close() throws IOException {
        writer.close();
    }
}
