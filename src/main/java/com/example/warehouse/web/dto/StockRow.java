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
        Long modelId,        // null для аксессуаров
        String modelCode,    // для аксессуаров = название типа (Платок, Мешок)
        Long accessoryTypeId,// null для оправ (НОВОЕ)
        String accessoryTypeName, // НОВОЕ
        Long colorId,
        String colorName,
        String colorCode,
        Long variantId,
        String barcode,
        String sizeLabel,    // пустая строка для аксессуаров
        int qty,
        int demandQty,
        int mainStockQty,
        boolean isAccessory  // НОВОЕ
) {
    public int freeQty() {
        return qty - demandQty;
    }

    public boolean deficit() {
        return freeQty() < 0;
    }

    public boolean isShowcaseDeficit() {
        boolean isSampleLocation = "SHOWCASE".equalsIgnoreCase(this.locationType) ||
                "SUITCASE".equalsIgnoreCase(this.locationType);
        return isSampleLocation && this.qty > 0 && this.mainStockQty == 0;
    }

    public String stockSummary() {
        return "В этой локации: " + qty + " · На осн. складе: " + mainStockQty + " · Нужно: " + demandQty;
    }
}