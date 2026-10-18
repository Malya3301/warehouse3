package com.example.warehouse.web.dto;

import java.util.List;

/**
 * Результат поиска по отсканированному коду (шаг 6).
 *
 * Один и тот же объект уходит и в JSON (/api/scan/{code}), и в модель страницы,
 * чтобы вёрстка и подписи не расходились между экраном сканера и другими местами.
 *
 * type: VARIANT — оправа (префикс 1), CELL — ячейка (префикс 2), UNKNOWN — неизвестный тип.
 */
public record ScanResult(
        boolean found,
        String type,
        String message,
        String barcode,
        String title,
        String subtitle,
        String url,
        int totalQty,
        int suitcaseQty,
        List<ScanCellRef> cells,
        List<ScanItemRef> items
) {
    /** Ячейка, где лежит вариант. */
    public record ScanCellRef(Long locationId, String code, String warehouseName, String locationType, int qty, String url) {
        public boolean suitcase() {
            return "SUITCASE".equals(locationType) || "SHOWCASE".equals(locationType);
        }

        public String typeLabel() {
            if ("SUITCASE".equals(locationType)) {
                return "Чемодан";
            }
            if ("SHOWCASE".equals(locationType)) {
                return "Витрина";
            }
            return "Ячейка";
        }
    }

    /** Что лежит в ячейке (строка содержимого). */
    public record ScanItemRef(Long variantId, String barcode, String title, String sizeLabel, int qty, String url) {
    }

    public static ScanResult notFound(String message) {
        return new ScanResult(false, "UNKNOWN", message, null, null, null, null, 0, 0, List.of(), List.of());
    }
}
