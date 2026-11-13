package com.example.warehouse.web.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TransferRequest {
    private Long sourceLocationId;
    private Long targetLocationId;

    // Режим: "VARIANT" (конкретный вариант), "WHOLE" (вся ячейка/модель), "SWAP" (обмен содержимым)
    private String mode;

    private Long variantId; // Заполняется, если mode = "VARIANT"
    private Integer qty;    // Заполняется, если mode = "VARIANT"
    private String comment;
}