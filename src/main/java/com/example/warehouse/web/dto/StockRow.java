package com.example.warehouse.web.dto;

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
        int demandQty,
        int mainStockQty // <--- ДОБАВИТЬ: количество на основном складе
) {
    public int freeQty() {
        return qty - demandQty;
    }

    public boolean deficit() {
        return freeQty() < 0;
    }

    // <--- ОБНОВИТЬ: красная метка только если на витрине есть товар, а на складе 0
    public boolean isShowcaseDeficit() {
        // Дефицит на витрине/чемодане = товар там есть (qty > 0),
        // но на обычных складах (не SUITCASE и не SHOWCASE) его НОЛЬ (mainStockQty == 0).
        boolean isSampleLocation = "SHOWCASE".equalsIgnoreCase(this.locationType) ||
                "SUITCASE".equalsIgnoreCase(this.locationType);

        return isSampleLocation && this.qty > 0 && this.mainStockQty == 0;
    }

    // <--- ОБНОВИТЬ: теперь текст честный и показывает полную картину
    public String stockSummary() {
        return "В этой локации: " + qty + " · На осн. складе: " + mainStockQty + " · Нужно: " + demandQty;
    }
}