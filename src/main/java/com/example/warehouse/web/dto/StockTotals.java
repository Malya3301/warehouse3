package com.example.warehouse.web.dto;

/** Итоги по текущему фильтру обзора склада. */
public record StockTotals(long qty, long variants, long models, long cells) {
    public static StockTotals empty() {
        return new StockTotals(0, 0, 0, 0);
    }
}
