package com.example.warehouse.web.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Raw form values are strings so malformed entries can be shown back without binding errors. */
@Getter
@Setter
public class ReceiveForm {
    private String brandId;
    private String newBrandName;
    private String existingModelId;
    private String newModelCode;
    private String newModelCost;
    private String locationId;
    private String warehouseId;
    private String rackCode;
    private String shelfNumber;
    private String comment;
    private Boolean newModelSunglasses; // Геттер и сеттер добавятся автоматически через @Getter @Setter
    // В класс ReceiveForm добавь:
    private String newModelMaterialId;
    private List<String> colorIds = new ArrayList<>();
    private List<String> finishIds = new ArrayList<>();
    private List<String> colorPositions = new ArrayList<>();
    private List<String> colorNames = new ArrayList<>();
    private List<String> colorCodes = new ArrayList<>();
    private List<String> colorHexes = new ArrayList<>();
    private List<String> colorGroups = new ArrayList<>();
    private List<String> sizeLens = new ArrayList<>();
    private List<String> sizeBridge = new ArrayList<>();
    private List<String> sizeTemple = new ArrayList<>();
    private List<String> noSize = new ArrayList<>();
    private List<String> lineQty = new ArrayList<>();
    private boolean accessory;          // чекбокс «🎁 Аксессуар»
    private String accessoryTypeId;     // тип аксессуара (обязателен при accessory=true)
    private String accessoryMaterialId; // материал аксессуара (опционален)
}
