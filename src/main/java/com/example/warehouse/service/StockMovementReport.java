package com.example.warehouse.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StockMovementReport {
    private static final ZoneId REPORT_ZONE = ZoneId.of("Europe/Moscow");

    private static final String REPORT_SQL = """
            WITH period_movements AS (
                SELECT m.id, m.variant_id, m.delta, m.location_id, m.unit_cost, o.id AS operation_id,
                       o.created_at, o.type, o.user_id, o.store_id, o.recipient, o.comment,
                       o.reason, o.reverses_id,
                       COALESCE(original.type, o.type) AS original_type,
                       SUM(m.delta) OVER (PARTITION BY o.id, m.variant_id) AS operation_delta
                FROM movements m
                JOIN operations o ON o.id = m.operation_id
                LEFT JOIN operations original ON original.id = o.reverses_id
                WHERE o.created_at >= :start AND o.created_at < :end AND m.delta <> 0
            ), external_movements AS (
                SELECT * FROM period_movements
                WHERE operation_delta <> 0
                   OR original_type NOT IN ('MOVE', 'TRANSFER', 'SWAP', 'SUITCASE_OUT', 'SUITCASE_BACK')
            ), balances AS (
                SELECT m.variant_id, SUM(m.delta) AS opening, 0::bigint AS incoming, 0::bigint AS outgoing,
                       0::numeric AS incoming_value, 0::numeric AS outgoing_value,
                       FALSE AS missing_incoming_cost, FALSE AS missing_outgoing_cost
                FROM movements m JOIN operations o ON o.id = m.operation_id
                WHERE o.created_at < :start
                GROUP BY m.variant_id HAVING SUM(m.delta) <> 0
                UNION ALL
                SELECT variant_id, 0, COALESCE(SUM(delta) FILTER (WHERE delta > 0), 0),
                       COALESCE(-SUM(delta) FILTER (WHERE delta < 0), 0),
                       COALESCE(SUM(delta * unit_cost) FILTER (WHERE delta > 0), 0),
                       COALESCE(-SUM(delta * unit_cost) FILTER (WHERE delta < 0), 0),
                       BOOL_OR(delta > 0 AND unit_cost IS NULL), BOOL_OR(delta < 0 AND unit_cost IS NULL)
                FROM external_movements
                GROUP BY variant_id
            ), report_rows AS (
                SELECT CASE WHEN m.delta > 0 THEN 0 ELSE 1 END AS sheet,
                       m.variant_id, m.created_at, m.operation_id, m.id AS movement_id,
                       m.type, ABS(m.delta::bigint) AS quantity, w.name AS warehouse, l.code AS location,
                       COALESCE(NULLIF(u.full_name, ''), u.username) AS employee,
                       COALESCE(NULLIF(m.recipient, ''), s.name) AS recipient,
                       CONCAT_WS(' · ', NULLIF(m.comment, ''), NULLIF(m.reason, '')) AS notes,
                       m.reverses_id, NULL::numeric AS opening, NULL::numeric AS incoming,
                       NULL::numeric AS outgoing, m.unit_cost, NULL::numeric AS incoming_value,
                       NULL::numeric AS outgoing_value
                FROM external_movements m
                JOIN locations l ON l.id = m.location_id
                JOIN warehouses w ON w.id = l.warehouse_id
                JOIN app_users u ON u.id = m.user_id
                LEFT JOIN stores s ON s.id = m.store_id
                UNION ALL
                SELECT 2, variant_id, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
                       SUM(opening), SUM(incoming), SUM(outgoing), NULL,
                       CASE WHEN NOT BOOL_OR(missing_incoming_cost) THEN SUM(incoming_value) END,
                       CASE WHEN NOT BOOL_OR(missing_outgoing_cost) THEN SUM(outgoing_value) END
                FROM balances
                GROUP BY variant_id
            )
            SELECT r.*, v.barcode, b.name AS brand, COALESCE(fm.code, at.name) AS model,
                   COALESCE(mat.name, am.name) AS material, fm.cost AS current_cost,
                   CASE WHEN NOT v.is_accessory AND (v.size_lens <> 0 OR v.size_bridge <> 0 OR v.size_temple <> 0)
                       THEN CONCAT_WS('-', v.size_lens, v.size_bridge, v.size_temple) END AS size,
                   COALESCE((SELECT STRING_AGG(c.name || CASE
                           WHEN c.color_group = 'TRANSPARENT' OR cf.is_default THEN ''
                           ELSE ' ' || LOWER(cf.name) END, ', ' ORDER BY vc.position)
                       FROM variant_colors vc JOIN colors c ON c.id = vc.color_id
                       JOIN color_finishes cf ON cf.id = vc.finish_id
                       WHERE vc.variant_id = v.id), legacy_color.name) AS colors
            FROM report_rows r
            JOIN variants v ON v.id = r.variant_id
            LEFT JOIN frame_models fm ON fm.id = v.model_id
            LEFT JOIN brands b ON b.id = COALESCE(fm.brand_id, v.brand_id)
            LEFT JOIN accessory_types at ON at.id = v.accessory_type_id
            LEFT JOIN materials mat ON mat.id = fm.material_id
            LEFT JOIN accessory_materials am ON am.id = v.accessory_material_id
            LEFT JOIN colors legacy_color ON legacy_color.id = v.color_id
            ORDER BY r.sheet, r.created_at, r.operation_id, r.movement_id, b.name, model, v.barcode
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public record Period(LocalDate from, LocalDate to) {
        public static Period parse(String from, String to) {
            if (from == null || from.isBlank()) {
                throw new IllegalArgumentException("Укажите начальную дату отчёта.");
            }
            LocalDate start = parseDate(from);
            LocalDate end = to == null || to.isBlank() ? LocalDate.now(REPORT_ZONE) : parseDate(to);
            if (end.isBefore(start)) {
                throw new IllegalArgumentException("Конечная дата не может быть раньше начальной.");
            }
            return new Period(start, end);
        }

        private static LocalDate parseDate(String value) {
            try {
                if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && !value.startsWith("0000")) {
                    return LocalDate.parse(value);
                }
            } catch (DateTimeParseException ignored) {
                // Use the same message for an invalid day and an invalid format.
            }
            throw new IllegalArgumentException("Укажите действительную дату.");
        }
    }

    @Transactional(readOnly = true)
    public byte[] create(Period period) {
        var output = new ByteArrayOutputStream();
        try (var workbook = new MovementWorkbook(output, period)) {
            writeRows(period, workbook::row);
            workbook.finish();
        } catch (MovementWorkbook.ReportTooLarge e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return output.toByteArray();
    }

    @Transactional(readOnly = true)
    public byte[] createCsv(Period period) {
        var output = new ByteArrayOutputStream();
        try (var csv = new MovementCsv(output)) {
            writeRows(period, csv::row);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return output.toByteArray();
    }

    @FunctionalInterface
    private interface RowWriter {
        void write(int section, Object[] values) throws IOException;
    }

    private void writeRows(Period period, RowWriter writer) {
        var dates = Map.of("start", period.from().atStartOfDay(REPORT_ZONE).toOffsetDateTime(),
                "end", period.to().plusDays(1).atStartOfDay(REPORT_ZONE).toOffsetDateTime());
        jdbc.execute(REPORT_SQL, dates, statement -> {
            statement.setFetchSize(1000);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) writer.write(rows.getInt("sheet"), cells(rows));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return null;
        });
    }

    private static Object[] cells(ResultSet row) throws SQLException {
        String brand = row.getString("brand");
        String model = row.getString("model");
        String material = row.getString("material");
        String colors = row.getString("colors");
        String size = row.getString("size");
        String barcode = row.getString("barcode");
        int sheet = row.getInt("sheet");
        if (sheet == 2) {
            BigDecimal cost = row.getBigDecimal("current_cost");
            BigDecimal opening = row.getBigDecimal("opening");
            BigDecimal incoming = row.getBigDecimal("incoming");
            BigDecimal outgoing = row.getBigDecimal("outgoing");
            BigDecimal closing = opening.add(incoming).subtract(outgoing);
            return new Object[]{brand, model, material, colors, size, barcode, opening, incoming, outgoing,
                    closing, cost, amount(cost, closing), row.getBigDecimal("incoming_value"),
                    row.getBigDecimal("outgoing_value")};
        }

        LocalDateTime time = row.getObject("created_at", OffsetDateTime.class)
                .atZoneSameInstant(REPORT_ZONE).toLocalDateTime();
        long quantity = row.getLong("quantity");
        BigDecimal cost = row.getBigDecimal("unit_cost");
        String operation = operationLabel(row.getString("type"), (Long) row.getObject("reverses_id"));
        return new Object[]{time, row.getLong("operation_id"), operation, brand, model, material, colors, size, barcode,
                row.getString("warehouse"), row.getString("location"), quantity, cost,
                amount(cost, BigDecimal.valueOf(quantity)), row.getString("employee"), row.getString("notes"),
                sheet == 1 ? row.getString("recipient") : null};
    }

    private static BigDecimal amount(BigDecimal cost, BigDecimal quantity) {
        return cost == null ? null : cost.multiply(quantity);
    }

    private static String operationLabel(String type, Long reversesId) {
        return switch (type) {
            case "RECEIPT" -> "Приёмка";
            case "SHIPMENT" -> "Отгрузка";
            case "ADJUSTMENT" -> "Корректировка";
            case "INVENTORY", "INVENTORY_POST" -> "Инвентаризация";
            case "CLEAR_CELL" -> "Очистка ячейки";
            case "STORE_SAMPLE", "LEFT_IN_STORE" -> "Образец оставлен в магазине";
            case "SUITCASE_OUT" -> "Передача в чемодан";
            case "SUITCASE_BACK" -> "Возврат из чемодана";
            case "MOVE", "TRANSFER" -> "Перемещение";
            case "SWAP" -> "Обмен ячеек";
            case "REVERSE" -> reversesId == null ? "Отмена операции" : "Отмена операции № " + reversesId;
            default -> "Другое движение";
        };
    }
}
