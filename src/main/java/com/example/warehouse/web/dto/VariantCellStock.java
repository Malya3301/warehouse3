package com.example.warehouse.web.dto;

/**
 * Позиция остатка варианта в конкретной ячейке (или чемодане/витрине).
 */
public record VariantCellStock(
        Long locationId,
        String locationCode,
        String warehouseName,
        String rackCode,
        Integer shelfNumber,
        Integer cellNumber,
        String locationType,
        int qty
) {
}
