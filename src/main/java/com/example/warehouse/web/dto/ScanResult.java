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
        List<ScanItemRef> items,
        String locationType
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

    /**
     * Что лежит в ячейке (строка содержимого).
     * modelId/modelCode нужны страницам, которые сканируют ячейку: приёмка сверяет модель
     * с отсканированной ячейкой сама, до отправки формы (правило «1 ячейка = 1 модель»).
     */
    public record ScanItemRef(Long variantId, Long modelId, String modelCode, String barcode,
                              String title, String sizeLabel, int qty, String url, boolean isAccessory) {
    }

    public static ScanResult notFound(String message) {
        return new ScanResult(false, "UNKNOWN", message, null, null, null, null, 0, 0, List.of(), List.of(), null);
    }

    /**
     * Ненайденный код с собственным заголовком на экране (например, «Неизвестный код»
     * для зарезервированного префикса чемоданов). Заголовок показывается крупно, message — пояснением.
     */
    public static ScanResult notFound(String title, String message) {
        return new ScanResult(false, "UNKNOWN", message, null, title, null, null, 0, 0, List.of(), List.of(), null);
    }
}
