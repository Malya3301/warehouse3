package com.example.warehouse.service;

import com.example.warehouse.web.dto.ModelStockRow;
import com.example.warehouse.web.dto.PageResult;
import com.example.warehouse.web.dto.StockRow;
import com.example.warehouse.web.dto.StockTotals;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/**
 * Обзор склада: одна страница со всеми ячейками (шаг 4).
 *
 * Особенности:
 *  - всё читается ОДНИМ запросом на страницу (никаких N+1): join'ы по каталогу и
 *    подзапрос потребности по заказам выполняются на стороне БД;
 *  - пагинация на стороне БД (LIMIT/OFFSET);
 *  - фильтры: склад, стеллаж, бренд, модель, цвет + текстовый поиск;
 *  - вкладки: склад / чемоданы / витрина. Чемоданы и витрина не входят в доступный остаток.
 */
@Service
@RequiredArgsConstructor
public class StockOverviewService {

    public static final int DEFAULT_PAGE_SIZE = 50;
    private static final List<Integer> ALLOWED_PAGE_SIZES = List.of(25, 50, 100, 200);

    /**
     * Статусы заказов, формирующие потребность. Держим в одном месте,
     * чтобы «Нужно по заказам» совпадало на всех экранах.
     */
    private static final String ACTIVE_ORDER_STATUSES = "'DRAFT','CONFIRMED'";

    private final NamedParameterJdbcTemplate jdbc;

    /** Фильтры обзора склада. null = «без фильтра». */
    public record Filters(
            Long warehouseId,
            String rackCode,
            Long brandId,
            Long modelId,
            Long colorId,
            String query,
            String tab
    ) {
        public static Filters empty() {
            return new Filters(null, null, null, null, null, null, "stock");
        }
    }

    public static int normalizePageSize(int size) {
        return ALLOWED_PAGE_SIZES.contains(size) ? size : DEFAULT_PAGE_SIZE;
    }

    public static int normalizePage(int page) {
        return Math.max(page, 0);
    }

    public static String normalizeTab(String tab) {
        if (tab == null) {
            return "stock";
        }
        return switch (tab.toLowerCase(Locale.ROOT)) {
            case "suitcases" -> "suitcases";
            case "showcase" -> "showcase";
            default -> "stock";
        };
    }

    // ─────────────────────────────── вкладки ───────────────────────────────

    /** Условие вкладки. Чемоданы/витрина не входят в доступный остаток склада. */
    private static String tabCondition(String tab) {
        return switch (normalizeTab(tab)) {
            case "suitcases" -> " AND l.type = 'SUITCASE' ";
            case "showcase" -> " AND (w.type = 'SHOWCASE' OR l.type = 'SHOWCASE') ";
            default -> " AND l.type <> 'SUITCASE' AND w.type <> 'SHOWCASE' ";
        };
    }

    // ─────────────────────────────── фильтры ───────────────────────────────

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params, Filters f) {
        if (f.warehouseId() != null) {
            sql.append(" AND l.warehouse_id = :warehouseId ");
            params.addValue("warehouseId", f.warehouseId());
        }
        if (f.rackCode() != null && !f.rackCode().isBlank()) {
            sql.append(" AND l.rack_code = :rackCode ");
            params.addValue("rackCode", f.rackCode().trim().toUpperCase());
        }
        if (f.brandId() != null) {
            sql.append(" AND b.id = :brandId ");
            params.addValue("brandId", f.brandId());
        }
        if (f.modelId() != null) {
            sql.append(" AND fm.id = :modelId ");
            params.addValue("modelId", f.modelId());
        }
        if (f.colorId() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM variant_colors vcf WHERE vcf.variant_id = v.id AND vcf.color_id = :colorId) ");
            params.addValue("colorId", f.colorId());
        }
        if (f.query() != null && !f.query().isBlank()) {
            sql.append("""
                     AND (b.name ILIKE :like
                          OR fm.code ILIKE :like
                          OR c.name ILIKE :like
                          OR c.code ILIKE :like
                          OR EXISTS (SELECT 1 FROM variant_colors vcf JOIN colors color_filter ON color_filter.id = vcf.color_id
                                     WHERE vcf.variant_id = v.id AND (color_filter.name ILIKE :like OR color_filter.code ILIKE :like))
                          OR v.barcode ILIKE :like
                          OR l.code ILIKE :like
                          OR l.rack_code ILIKE :like)
                    """);
            params.addValue("like", "%" + f.query().trim() + "%");
        }
    }

    /** Общий FROM/JOIN для обоих видов: остатки + каталог + потребность по заказам. */
    private static final String BASE_FROM = """
            FROM stock s
            JOIN locations   l  ON l.id  = s.location_id
            JOIN warehouses  w  ON w.id  = l.warehouse_id
            JOIN variants    v  ON v.id  = s.variant_id
            JOIN frame_models fm ON fm.id = v.model_id
            JOIN brands      b  ON b.id  = fm.brand_id
            LEFT JOIN colors c  ON c.id  = v.color_id
            LEFT JOIN (
                SELECT i.variant_id, SUM(i.qty) AS demand
                FROM store_order_items i
                JOIN store_orders o ON o.id = i.order_id
                WHERE o.status IN (%s)
                GROUP BY i.variant_id
            ) d ON d.variant_id = v.id
            """.formatted(ACTIVE_ORDER_STATUSES);

    private static final String MAIN_STOCK_SUBQUERY = """
            (SELECT COALESCE(SUM(s_main.qty), 0)
             FROM stock s_main
             JOIN locations l_main ON s_main.location_id = l_main.id
             JOIN warehouses w_main ON l_main.warehouse_id = w_main.id
             WHERE s_main.variant_id = v.id
               AND l_main.type <> 'SUITCASE'
               AND w_main.type <> 'SHOWCASE')
            """;

    // ─────────────────────────── вид «по ячейкам» ───────────────────────────

    private static final String CELL_SELECT = """
            SELECT w.name AS warehouse_name,
                   l.id AS location_id, l.code AS location_code, l.rack_code,
                   l.shelf_number, l.cell_number, l.type AS location_type,
                   b.id AS brand_id, b.name AS brand_name,
                   fm.id AS model_id, fm.code AS model_code,
                   c.id AS color_id, (SELECT string_agg(vc_color.name || CASE
                       WHEN vc_color.color_group = 'TRANSPARENT' OR vc_finish.is_default THEN ''
                       ELSE ' ' || lower(vc_finish.name) END, ', ' ORDER BY vc.position)
                       FROM variant_colors vc JOIN colors vc_color ON vc_color.id = vc.color_id
                       JOIN color_finishes vc_finish ON vc_finish.id = vc.finish_id
                       WHERE vc.variant_id = v.id) AS color_name,
                   (SELECT string_agg(vc_color.code, ', ' ORDER BY vc.position)
                    FROM variant_colors vc JOIN colors vc_color ON vc_color.id = vc.color_id
                    WHERE vc.variant_id = v.id) AS color_code,
                   v.id AS variant_id, v.barcode,
                   v.size_lens, v.size_bridge, v.size_temple,
                   s.qty,
                   COALESCE(d.demand, 0) AS demand,
                   """ + MAIN_STOCK_SUBQUERY + """ 
            AS main_stock_qty
            """ + BASE_FROM;
    @Transactional(readOnly = true)
    public PageResult<StockRow> byCells(Filters filters, int page, int size) {
        int p = normalizePage(page);
        int s = normalizePageSize(size);

        StringBuilder where = new StringBuilder(" WHERE s.qty > 0 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(where, params, filters);
        where.append(tabCondition(filters.tab()));

        String countSql = "SELECT COUNT(*) " + BASE_FROM + where;
        Long total = jdbc.queryForObject(countSql, params, Long.class);
        long totalElements = total == null ? 0 : total;

        String sql = CELL_SELECT + where
                + " ORDER BY w.name, l.rack_code NULLS FIRST, l.shelf_number NULLS LAST, l.cell_number NULLS LAST,"
                + " b.name, fm.code, c.name, v.size_lens"
                + " LIMIT :limit OFFSET :offset";
        params.addValue("limit", s);
        params.addValue("offset", (long) p * s);

        List<StockRow> rows = jdbc.query(sql, params, StockOverviewService::mapStockRow);
        return new PageResult<>(rows, p, s, totalElements);
    }

    private static StockRow mapStockRow(ResultSet rs, int rowNum) throws SQLException {
        return new StockRow(
                rs.getString("warehouse_name"),
                rs.getLong("location_id"),
                rs.getString("location_code"),
                rs.getString("rack_code"),
                (Integer) rs.getObject("shelf_number"),
                (Integer) rs.getObject("cell_number"),
                rs.getString("location_type"),
                rs.getLong("brand_id"),
                rs.getString("brand_name"),
                rs.getLong("model_id"),
                rs.getString("model_code"),
                (Long) rs.getObject("color_id"),
                rs.getString("color_name"),
                rs.getString("color_code"),
                rs.getLong("variant_id"),
                rs.getString("barcode"),
                rs.getInt("size_lens") + "-" + rs.getInt("size_bridge") + "-" + rs.getInt("size_temple"),
                rs.getInt("qty"),
                rs.getInt("demand"),
                rs.getInt("main_stock_qty")// <--- ДОБАВИТЬ
        );

    }

    // ─────────────────────────── вид «по моделям» ───────────────────────────

    @Transactional(readOnly = true)
    public PageResult<ModelStockRow> byModels(Filters filters, int page, int size) {
        int p = normalizePage(page);
        int s = normalizePageSize(size);

        StringBuilder where = new StringBuilder(" WHERE s.qty > 0 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(where, params, filters);
        where.append(tabCondition(filters.tab()));

        // Одна строка = вариант (модель + цвет + размер), как требует AGENTS.md.
        String countSql = "SELECT COUNT(DISTINCT v.id) " + BASE_FROM + where;
        Long total = jdbc.queryForObject(countSql, params, Long.class);
        long totalElements = total == null ? 0 : total;

        String sql = """
                SELECT b.name AS brand_name, fm.code AS model_code,
                       (SELECT string_agg(vc_color.name || CASE
                           WHEN vc_color.color_group = 'TRANSPARENT' OR vc_finish.is_default THEN ''
                           ELSE ' ' || lower(vc_finish.name) END, ', ' ORDER BY vc.position)
                        FROM variant_colors vc JOIN colors vc_color ON vc_color.id = vc.color_id
                        JOIN color_finishes vc_finish ON vc_finish.id = vc.finish_id
                        WHERE vc.variant_id = v.id) AS color_name,
                       (SELECT string_agg(vc_color.code, ', ' ORDER BY vc.position)
                        FROM variant_colors vc JOIN colors vc_color ON vc_color.id = vc.color_id
                        WHERE vc.variant_id = v.id) AS color_code,
                       v.id AS variant_id, v.barcode,
                       v.size_lens, v.size_bridge, v.size_temple,
                       SUM(s.qty) AS qty,
                       MAX(COALESCE(d.demand, 0)) AS demand,
                       COUNT(DISTINCT l.id) AS cell_count,
                   STRING_AGG(DISTINCT l.code, ', ' ORDER BY l.code) AS cells,
                   """ + MAIN_STOCK_SUBQUERY + """ 
            AS main_stock_qty
            """ + BASE_FROM + where + """
                 GROUP BY b.name, fm.code, c.name, c.code, v.id, v.barcode,
                          v.size_lens, v.size_bridge, v.size_temple
                 ORDER BY b.name, fm.code, c.name, v.size_lens
                 LIMIT :limit OFFSET :offset
                """;
        params.addValue("limit", s);
        params.addValue("offset", (long) p * s);

        List<ModelStockRow> rows = jdbc.query(sql, params, (rs, rowNum) -> new ModelStockRow(
                rs.getString("brand_name"),
                rs.getString("model_code"),
                rs.getString("color_name"),
                rs.getString("color_code"),
                rs.getInt("size_lens") + "-" + rs.getInt("size_bridge") + "-" + rs.getInt("size_temple"),
                rs.getLong("variant_id"),
                rs.getString("barcode"),
                rs.getInt("qty"),
                rs.getInt("demand"),
                rs.getInt("cell_count"),
                rs.getString("cells"),
                rs.getInt("main_stock_qty") // <--- ДОБАВИТЬ
        ));
        return new PageResult<>(rows, p, s, totalElements);
    }

    // ─────────────────────────────── итоги ───────────────────────────────

    /** Итоги по текущему фильтру: количество, вариантов, моделей, ячеек. */
    @Transactional(readOnly = true)
    public StockTotals totals(Filters filters) {
        StringBuilder where = new StringBuilder(" WHERE s.qty > 0 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(where, params, filters);
        where.append(tabCondition(filters.tab()));

        String sql = "SELECT COALESCE(SUM(s.qty), 0) AS qty,"
                + " COUNT(DISTINCT v.id) AS variants,"
                + " COUNT(DISTINCT fm.id) AS models,"
                + " COUNT(DISTINCT l.id) AS cells "
                + BASE_FROM + where;

        return jdbc.queryForObject(sql, params, (rs, rowNum) -> new StockTotals(
                rs.getLong("qty"), rs.getLong("variants"), rs.getLong("models"), rs.getLong("cells")));
    }

    /** Итог по вкладке (без пользовательских фильтров) — для подписи на вкладке. */
    public record TabTotals(long stock, long suitcases, long showcase) {
    }

    /**
     * Итоги сразу по трём вкладкам ОДНИМ запросом (вместо трёх отдельных вызовов totals()).
     */
    @Transactional(readOnly = true)
    public TabTotals tabTotals() {
        String sql = """
                SELECT
                    COALESCE(SUM(s.qty) FILTER (WHERE l.type <> 'SUITCASE' AND w.type <> 'SHOWCASE'), 0) AS stock_qty,
                    COALESCE(SUM(s.qty) FILTER (WHERE l.type = 'SUITCASE'), 0) AS suitcase_qty,
                    COALESCE(SUM(s.qty) FILTER (WHERE w.type = 'SHOWCASE' OR l.type = 'SHOWCASE'), 0) AS showcase_qty
                FROM stock s
                JOIN locations l ON l.id = s.location_id
                JOIN warehouses w ON w.id = l.warehouse_id
                WHERE s.qty > 0
                """;
        return jdbc.queryForObject(sql, new MapSqlParameterSource(), (rs, rowNum) -> new TabTotals(
                rs.getLong("stock_qty"), rs.getLong("suitcase_qty"), rs.getLong("showcase_qty")));
    }
}
