package com.example.warehouse.web.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CellInfo {
    private Long id;
    private String code;
    private String status; // EMPTY, SAME_MODEL, OTHER_MODEL
    private String modelName; // Код модели, если ячейка занята
    private int totalQty; // Общее количество в ячейке

    public CellInfo(Long id, String code, String status, String modelName, int totalQty) {
        this.id = id;
        this.code = code;
        this.status = status;
        this.modelName = modelName;
        this.totalQty = totalQty;
    }
}