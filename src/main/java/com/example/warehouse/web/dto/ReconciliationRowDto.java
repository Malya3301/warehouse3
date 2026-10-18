package com.example.warehouse.web.dto;

import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Variant;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ReconciliationRowDto {
    private Variant variant;
    private Location location;
    private int stockQty;
    private int movementsSum;
    private int discrepancy;
}
