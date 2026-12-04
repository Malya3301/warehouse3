package com.example.warehouse.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class MovementCsvTest {
    @Test
    void usesStableFieldsAndProtectsSpreadsheetText() throws IOException {
        var output = new ByteArrayOutputStream();
        try (var csv = new MovementCsv(output)) {
            csv.row(0, new Object[]{
                    LocalDateTime.of(2026, 12, 4, 9, 30, 50), 123L, "Приёмка",
                    "Бренд", "0020", null, "Прозрачный", null, "00001234",
                    "Склад", "Ячейка", 1L, new BigDecimal("1.20"), new BigDecimal("1.20"),
                    "Сотрудник", "  =1+1; \"Тест\"\nПродолжение", null});
        }

        assertThat(output.toString(StandardCharsets.UTF_8))
                .startsWith("\uFEFF\"Раздел\";\"Дата и время (МСК)\"")
                .contains("\r\n\"Приход\";2026-12-04 09:30:50;123;\"Приёмка\";")
                .contains(";\"Бренд\";\"0020\";;\"Прозрачный\";;\"00001234\";")
                .contains(";1;1.20;1.20;\"Сотрудник\";\"'  =1+1; \"\"Тест\"\"\nПродолжение\"")
                .endsWith("\r\n");
    }
}
