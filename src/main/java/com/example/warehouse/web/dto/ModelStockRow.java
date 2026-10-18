package com.example.warehouse.web.dto;

/**
 * Строка обзора склада в разрезе модели: бренд, модель, цвет, размер, общий остаток и список ячеек.
 */
public record ModelStockRow(
        String brandName,
        String modelCode,
        String colorName,
        String colorCode,
        String sizeLabel,
        long variantId,
        String barcode,
        int qty,
        int demandQty,
        int cellCount,
        String cells
) {
    public int freeQty() {
        return qty - demandQty;
    }

    public boolean deficit() {
        return freeQty() < 0;
    }

    public String stockSummary() {
        return "На складе: " + qty + " · Нужно по заказам: " + demandQty + " · Свободно: " + freeQty();
    }
}
