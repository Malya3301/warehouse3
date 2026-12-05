package com.example.warehouse.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DictionaryExport {
    private static final String STATUS = "CASE WHEN is_archived THEN 'В архиве' ELSE 'Активна' END";
    private final JdbcTemplate jdbc;

    private record Table(String sql, String[] headers) {
        Table(String sql, String headers) {
            this(sql, headers.split("\\|"));
        }
    }

    @Transactional(readOnly = true)
    public Optional<byte[]> create(String type, Long parentId, boolean csv) {
        Table table = switch (type) {
            case "brands", "materials", "shapes", "genders" -> simple(type);
            case "accessory-types" -> simple("accessory_types");
            case "accessory-materials" -> simple("accessory_materials");
            case "colors" -> new Table("""
                    SELECT id, code, name, short_name, hex,
                        CASE color_group WHEN 'METAL' THEN 'Металл' WHEN 'TRANSPARENT' THEN 'Прозрачный'
                            ELSE 'Обычный' END, sort_order,
                        CASE WHEN is_archived THEN 'В архиве' ELSE 'Активна' END
                    FROM colors ORDER BY sort_order NULLS LAST, lower(name), id
                    """, "ID|Код|Название|Короткое название|HEX|Группа|Порядок|Статус");
            case "color-finishes" -> new Table("""
                    SELECT id, name, sort_order, CASE WHEN is_default THEN 'Да' ELSE 'Нет' END,
                        CASE WHEN active THEN 'Активна' ELSE 'Отключена' END
                    FROM color_finishes ORDER BY sort_order, lower(name), id
                    """, "ID|Название|Порядок|По умолчанию|Статус");
            case "stores" -> new Table("SELECT id, name, address, contact_info, phone, note, " + STATUS
                    + " FROM stores ORDER BY lower(name), id", "ID|Название|Адрес|Контакт|Телефон|Примечание|Статус");
            case "models" -> new Table("""
                    SELECT m.id, b.name, m.code, g.name, mt.name, s.name, m.cost,
                        CASE WHEN m.is_sunglasses THEN 'Да' ELSE 'Нет' END,
                        CASE WHEN m.is_archived THEN 'В архиве' ELSE 'Активна' END
                    FROM frame_models m JOIN brands b ON b.id = m.brand_id
                    LEFT JOIN genders g ON g.id = m.gender_id
                    LEFT JOIN materials mt ON mt.id = m.material_id
                    LEFT JOIN shapes s ON s.id = m.shape_id
                    WHERE b.id = ? ORDER BY m.code DESC, m.id
                    """, "ID|Бренд|Код модели|Пол|Материал|Форма|Стоимость, ₽|Солнцезащитная|Статус");
            case "variants" -> new Table("""
                    SELECT v.id, b.name, m.code, v.barcode, COALESCE((
                        SELECT string_agg(c.name || CASE
                            WHEN c.color_group = 'TRANSPARENT' OR f.is_default THEN '' ELSE ' ' || lower(f.name) END,
                            ', ' ORDER BY vc.position)
                        FROM variant_colors vc JOIN colors c ON c.id = vc.color_id
                        JOIN color_finishes f ON f.id = vc.finish_id WHERE vc.variant_id = v.id), legacy.name),
                        NULLIF(v.size_lens, 0), NULLIF(v.size_bridge, 0), NULLIF(v.size_temple, 0),
                        CASE WHEN v.is_archived THEN 'В архиве' ELSE 'Активна' END
                    FROM variants v JOIN frame_models m ON m.id = v.model_id JOIN brands b ON b.id = m.brand_id
                    LEFT JOIN colors legacy ON legacy.id = v.color_id
                    WHERE m.id = ? ORDER BY v.barcode, v.id
                    """, "ID|Бренд|Код модели|Штрихкод|Цвета|Линза|Мост|Дужка|Статус");
            default -> null;
        };
        boolean scoped = "models".equals(type) || "variants".equals(type);
        if (table == null || scoped != (parentId != null)) return Optional.empty();
        if (scoped && !parentExists(type, parentId)) return Optional.empty();
        List<Object[]> rows = jdbc.query(table.sql(), (rs, rowNumber) -> {
            Object[] row = new Object[table.headers().length];
            for (int i = 0; i < row.length; i++) row[i] = rs.getObject(i + 1);
            return row;
        }, scoped ? new Object[]{parentId} : new Object[0]);
        var output = new ByteArrayOutputStream();
        try {
            if (csv) {
                try (var writer = new MovementCsv(output, table.headers())) {
                    for (Object[] row : rows) writer.writeRecord(row);
                }
            } else {
                try (var workbook = new MovementWorkbook(output, table.headers())) {
                    for (Object[] row : rows) workbook.row(0, row);
                    workbook.finish();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Optional.of(output.toByteArray());
    }

    private boolean parentExists(String type, Long id) {
        String parents = "models".equals(type) ? "brands" : "frame_models";
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM " + parents + " WHERE id = ?)",
                Boolean.class, id));
    }

    private static Table simple(String table) {
        // Only the fixed table names from the switch above reach this method.
        return new Table("SELECT id, name, " + STATUS + " FROM " + table + " ORDER BY lower(name), id",
                "ID|Название|Статус");
    }
}
