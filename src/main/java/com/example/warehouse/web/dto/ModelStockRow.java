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
        String cells,
        int mainStockQty,
        boolean isAccessory
) {
    public int freeQty() {
        return qty - demandQty;
    }

    public boolean deficit() {
        return freeQty() < 0;
    }

    public boolean isShowcaseDeficit() {
        // Для вида "по моделям" мы не знаем тип конкретной локации в строке,
        // но если общий остаток на обычных складах равен 0, значит,
        // все доступные штуки размазаны по образцам (витринам/чемоданам).
        return this.mainStockQty == 0 && this.qty > 0;
    }

    public String stockSummary() {
        return "На складе: " + qty + " · Нужно по заказам: " + demandQty + " · Свободно: " + freeQty();
    }
}
