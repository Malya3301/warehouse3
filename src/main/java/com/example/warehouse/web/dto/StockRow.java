package com.example.warehouse.web.dto;

/**
 * Строка обзора склада: конкретный вариант в конкретной ячейке.
 * Формат остатка с потребностью по заказам — единый для всего приложения (см. AGENTS.md).
 */
public record StockRow(
        String warehouseName,
        Long locationId,
        String locationCode,
        String rackCode,
        Integer shelfNumber,
        Integer cellNumber,
        String locationType,
        Long brandId,
        String brandName,
        Long modelId,
        String modelCode,
        Long colorId,
        String colorName,
        String colorCode,
        Long variantId,
        String barcode,
        String sizeLabel,
        int qty,
        int demandQty
) {
    public int freeQty() {
        return qty - demandQty;
    }

    public boolean deficit() {
        return freeQty() < 0;
    }

    /** Точный формат из AGENTS.md: «На складе: X · Нужно по заказам: Y · Свободно: X − Y». */
    public String stockSummary() {
        return "На складе: " + qty + " · Нужно по заказам: " + demandQty + " · Свободно: " + freeQty();
    }
}
