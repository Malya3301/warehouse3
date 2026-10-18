package com.example.warehouse.web.dto;

/**
 * Строка выгрузки для экранов «детали» и «итог»: что, откуда и сколько списано.
 */
public record ShipmentRowDto(
        Long variantId,
        String variantBarcode,
        String brandName,
        String modelCode,
        String colorName,
        String sizeLabel,
        Long locationId,
        String locationCode,
        int qty
) {
}
