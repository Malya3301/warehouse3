package com.example.warehouse.catalog.repository;

public interface StockReconciliationProjection {
    Long getVariantId();
    Long getLocationId();
    Integer getStockQty();
    Integer getMovementsSum();
}
