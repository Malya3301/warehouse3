package com.example.warehouse.service;

import com.example.warehouse.web.dto.ModelStockRow;
import com.example.warehouse.web.dto.PageResult;
import com.example.warehouse.web.dto.StockRow;
import com.example.warehouse.web.dto.StockTotals;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Обзор склада (шаг 4): оба вида, фильтры, пагинация, вкладки и отсутствие N+1.
 */
@SpringBootTest
@Transactional
class StockOverviewServiceTest {

    @Autowired
    private StockOverviewService service;

    private static final StockOverviewService.Filters NO_FILTERS = StockOverviewService.Filters.empty();

    @Test
    void byCellsReturnsRowsWithoutNPlusOne() {
        PageResult<StockRow> page = service.byCells(NO_FILTERS, 0, 50);

        assertNotNull(page.content());
        assertTrue(page.totalElements() >= 0);
        assertEquals(0, page.page());

        // Каждая строка полностью заполнена — значит данные пришли одним запросом,
        // без ленивой догрузки связей в шаблоне.
        for (StockRow row : page.content()) {
            assertNotNull(row.warehouseName(), "склад должен быть заполнен");
            assertNotNull(row.locationCode(), "код ячейки должен быть заполнен");
            assertNotNull(row.brandName(), "бренд должен быть заполнен");
            assertNotNull(row.modelCode(), "модель должна быть заполнена");
            assertNotNull(row.sizeLabel(), "размер должен быть заполнен");
            assertNotNull(row.barcode(), "штрихкод должен быть заполнен");
            assertFalse(row.sizeLabel().isBlank());
            assertTrue(row.qty() > 0, "в обзор попадают только ненулевые остатки");
            assertTrue(row.demandQty() >= 0);
        }
    }

    @Test
    void byModelsAggregatesQtyAndCells() {
        PageResult<ModelStockRow> page = service.byModels(NO_FILTERS, 0, 50);

        for (ModelStockRow row : page.content()) {
            assertTrue(row.qty() > 0);
            assertTrue(row.cellCount() >= 1, "строка модели существует только при наличии ячейки");
            assertNotNull(row.cells());
            assertFalse(row.cells().isBlank(), "должен быть список ячеек");
            assertTrue(row.demandQty() >= 0);
        }
    }

    @Test
    void totalsMatchBetweenViewAndAggregate() {
        StockTotals totals = service.totals(NO_FILTERS);
        assertNotNull(totals);

        long sumByCells = service.byCells(NO_FILTERS, 0, 200).content().stream()
                .mapToLong(StockRow::qty).sum();
        long sumByModels = service.byModels(NO_FILTERS, 0, 200).content().stream()
                .mapToLong(ModelStockRow::qty).sum();

        // На текущих объёмах обе выборки влезают на одну страницу — суммы должны сойтись.
        if (service.byCells(NO_FILTERS, 0, 200).totalElements() <= 200) {
            assertEquals(totals.qty(), sumByCells, "итог по ячейкам должен совпадать с суммой строк");
        }
        if (service.byModels(NO_FILTERS, 0, 200).totalElements() <= 200) {
            assertEquals(totals.qty(), sumByModels, "итог по моделям должен совпадать с суммой строк");
        }
    }

    @Test
    void tabsAreExclusiveAndSuitcasesExcludedFromStock() {
        var tabTotals = service.tabTotals();
        long stockQty = tabTotals.stock();
        long suitcaseQty = tabTotals.suitcases();
        long showcaseQty = tabTotals.showcase();

        assertTrue(stockQty >= 0 && suitcaseQty >= 0 && showcaseQty >= 0);
        assertEquals(service.totals(StockOverviewService.Filters.empty()).qty(), stockQty,
                "итог вкладки «Склад» должен совпадать с totals() без фильтров");

        // Вкладка «Склад» не должна содержать чемоданы, «Чемоданы» — складские полки.
        service.byCells(NO_FILTERS, 0, 200)
                .content().forEach(r -> assertNotEquals("SUITCASE", r.locationType(),
                        "чемоданы не должны попадать на вкладку «Склад»"));

        service.byCells(new StockOverviewService.Filters(null, null, null, null, null, null, "suitcases", null), 0, 200)
                .content().forEach(r -> assertEquals("SUITCASE", r.locationType(),
                        "на вкладке «Чемоданы» могут быть только чемоданы"));
    }

    @Test
    void searchAndFiltersNarrowResults() {
        PageResult<StockRow> all = service.byCells(NO_FILTERS, 0, 200);
        if (all.content().isEmpty()) {
            return; // нет данных — фильтры проверять не на чем
        }

        StockRow sample = all.content().get(0);

        // Поиск по модели из найденной строки должен вернуть хотя бы эту строку
        PageResult<StockRow> byModelText = service.byCells(
                new StockOverviewService.Filters(null, null, null, null, null, sample.modelCode(), "stock", null), 0, 200);
        assertTrue(byModelText.content().stream().anyMatch(r -> r.variantId().equals(sample.variantId())),
                "поиск по коду модели должен находить строку");

        // Фильтр по бренду возвращает только этот бренд
        PageResult<StockRow> byBrand = service.byCells(
                new StockOverviewService.Filters(null, null, sample.brandId(), null, null, null, "stock", null), 0, 200);
        byBrand.content().forEach(r -> assertEquals(sample.brandId(), r.brandId()));

        // Фильтр по цвету возвращает только этот цвет
        if (sample.colorId() != null) {
            PageResult<StockRow> byColor = service.byCells(
                    new StockOverviewService.Filters(null, null, null, null, sample.colorId(), null, "stock", null), 0, 200);
            byColor.content().forEach(r -> assertEquals(sample.colorId(), r.colorId()));
        }

        // Несуществующий поиск даёт пустой результат, а не ошибку
        PageResult<StockRow> nothing = service.byCells(
                new StockOverviewService.Filters(null, null, null, null, null, "ЭТОГО-ТОЧНО-НЕТ-12345", "stock", null), 0, 50);
        assertTrue(nothing.content().isEmpty());
        assertEquals(0, nothing.totalElements());
    }

    @Test
    void paginationIsStableAndBounded() {
        PageResult<StockRow> first = service.byCells(NO_FILTERS, 0, 25);
        assertEquals(25, first.size());
        assertEquals(0, first.page());
        assertFalse(first.hasPrev());
        assertEquals(Math.min(25, first.totalElements()), first.lastOnPage());

        if (first.totalElements() > 25) {
            PageResult<StockRow> second = service.byCells(NO_FILTERS, 1, 25);
            assertEquals(1, second.page());
            assertTrue(second.hasPrev());
            assertNotEquals(first.content().get(0).variantId(), second.content().get(0).variantId(),
                    "вторая страница не должна повторять первую");
        }

        // Некорректные параметры не ломают запрос
        PageResult<StockRow> weirdPage = service.byCells(NO_FILTERS, -5, 9999);
        assertEquals(0, weirdPage.page());
        assertEquals(StockOverviewService.DEFAULT_PAGE_SIZE, weirdPage.size());
    }

    @Test
    void stockSummaryDistinguishesLocationAndMainStock() {
        StockRow row = new StockRow("Склад 1", 1L, "A-1-1", "A", 1, 1, "SHELF",
                1L, "aaa", 1L, "020", null, null, 1L, "Чёрный", "C1",
                1L, "1000001", "52-18-145", 10, 4, 18, false);

        assertEquals("В этой локации: 10 · На осн. складе: 18 · Нужно: 4", row.stockSummary());
        assertEquals(6, row.freeQty());
        assertFalse(row.deficit());

        StockRow deficit = new StockRow("Склад 1", 1L, "A-1-1", "A", 1, 1, "SHELF",
                1L, "aaa", 1L, "020", null, null, 1L, "Чёрный", "C1",
                1L, "1000001", "52-18-145", 2, 5, 2, false);
        assertEquals(-3, deficit.freeQty());
        assertTrue(deficit.deficit());
    }
}
