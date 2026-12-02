package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.VariantCellStock;
import com.example.warehouse.web.dto.VariantChangeRow;
import com.example.warehouse.service.BarcodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Страница варианта: штрихкод картинкой, остатки по ячейкам, чемоданы,
 * потребность по заказам, последние движения и кнопка печати этикеток.
 */
@Controller
@RequestMapping("/variants")
@RequiredArgsConstructor
@Slf4j
public class VariantController {

    private final VariantRepository variantRepository;
    private final StockRepository stockRepository;
    private final MovementRepository movementRepository;
    private final StoreOrderItemRepository storeOrderItemRepository;
    private final BarcodeService barcodeService;
    private final VariantChangeRepository variantChangeRepository;

    @GetMapping("/{id}")
    public String showVariant(@PathVariable Long id, ModelMap modelMap) {
        Variant variant = variantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Вариант не найден"));

        List<Stock> stocks = stockRepository.findByVariantId(id);

        List<VariantCellStock> cells = new ArrayList<>();
        List<VariantCellStock> suitcases = new ArrayList<>();
        int availableQty = 0;
        int suitcaseQty = 0;

        for (Stock s : stocks) {
            if (s.getQty() == 0) continue;
            Location loc = s.getLocation();
            String warehouseName = loc.getWarehouse() != null ? loc.getWarehouse().getName() : "";
            String type = "SUITCASE".equals(loc.getType()) ? "SUITCASE" : loc.isShowcase() ? "SHOWCASE" : loc.getType();
            VariantCellStock row = new VariantCellStock(
                    loc.getId(), loc.getCode(), warehouseName, loc.getRackCode(),
                    loc.getShelfNumber(), loc.getCellNumber(), type, s.getQty());

            if ("SUITCASE".equals(type) || "SHOWCASE".equals(type)) {
                suitcases.add(row);
                suitcaseQty += s.getQty();
            } else {
                cells.add(row);
                availableQty += s.getQty();
            }
        }

        int demandQty = storeOrderItemRepository.sumQtyInActiveOrders(id);
        List<StoreOrderItem> activeOrders = storeOrderItemRepository.findActiveByVariantId(id);
        List<Movement> movements = movementRepository.findByVariantIdOrderByOperationCreatedAtDesc(id);
        List<Movement> lastMovements = movements.size() > 20 ? movements.subList(0, 20) : movements;
        boolean neverReceived = (availableQty == 0 && suitcaseQty == 0 && movements.isEmpty());

        // === Универсальные поля (работают и для оправ, и для аксессуаров) ===
        boolean isAccessory = variant.isAccessory();
        String brandName;
        String modelCode;
        List<Breadcrumb> breadcrumbs;

        if (isAccessory) {
            Brand brand = variant.getBrand();
            brandName = brand != null ? brand.getName() : "—";
            String typeName = variant.getAccessoryType() != null ? variant.getAccessoryType().getName() : "Аксессуар";
            modelCode = typeName;

            breadcrumbs = List.of(
                    Breadcrumb.of("/", "Главная"),
                    Breadcrumb.of("/stock/accessories", "🎁 Аксессуары"),
                    Breadcrumb.current(brandName + " · " + typeName));
        } else {
            FrameModel model = variant.getFrameModel();
            Brand brand = model.getBrand();
            brandName = brand.getName();
            modelCode = model.getCode();

            breadcrumbs = List.of(
                    Breadcrumb.of("/", "Главная"),
                    Breadcrumb.of("/dictionaries/brands/" + brand.getId() + "/models", brand.getName()),
                    Breadcrumb.of("/dictionaries/models/" + model.getId() + "/variants", "Модель " + model.getCode()),
                    Breadcrumb.current(variant.getColorsLabel() + " " + sizeLabel(variant)));

            modelMap.addAttribute("model", model);
            modelMap.addAttribute("brand", brand);
        }

        modelMap.addAttribute("isAccessory", isAccessory);
        modelMap.addAttribute("brandName", brandName);
        modelMap.addAttribute("modelCode", modelCode);
        modelMap.addAttribute("neverReceived", neverReceived);
        modelMap.addAttribute("variant", variant);
        modelMap.addAttribute("breadcrumbs", breadcrumbs);
        modelMap.addAttribute("cells", cells);
        modelMap.addAttribute("suitcases", suitcases);
        modelMap.addAttribute("availableQty", availableQty);
        modelMap.addAttribute("suitcaseQty", suitcaseQty);
        modelMap.addAttribute("totalQty", availableQty + suitcaseQty);
        modelMap.addAttribute("demandQty", demandQty);
        modelMap.addAttribute("sizeLabel", sizeLabel(variant));
        modelMap.addAttribute("activeOrders", activeOrders);
        modelMap.addAttribute("lastMovements", lastMovements);
        modelMap.addAttribute("changes", recentChanges(id));
        return "variants/show";
    }

    /**
     * Страница печати этикеток для варианта. Открывается в новой вкладке.
     * Размер этикетки настраивается: 40x30 или 30x20 мм (принтер Xprinter XP-385B, 203 dpi).
     */
    @GetMapping("/{id}/print")
    public String printLabels(@PathVariable Long id,
                              @RequestParam(defaultValue = "40x30") String size,
                              @RequestParam(required = false) Integer qty,
                              @RequestParam(required = false) Integer count,
                              ModelMap modelMap) {
        Variant variant = variantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Вариант не найден"));

        String labelSize = normalizeSize(size);
        int requested = (count != null && count > 0) ? count : (qty != null && qty > 0 ? qty : 1);
        int copies = Math.min(Math.max(requested, 1), 500);

        boolean isAccessory = variant.isAccessory();
        String brandName;
        String modelCode;
        List<Breadcrumb> breadcrumbs;

        if (isAccessory) {
            Brand brand = variant.getBrand();
            brandName = brand != null ? brand.getName() : "—";
            String typeName = variant.getAccessoryType() != null ? variant.getAccessoryType().getName() : "Аксессуар";
            modelCode = typeName;
            breadcrumbs = List.of(
                    Breadcrumb.of("/", "Главная"),
                    Breadcrumb.of("/stock/accessories", "🎁 Аксессуары"),
                    Breadcrumb.current("Печать этикеток"));
        } else {
            FrameModel model = variant.getFrameModel();
            Brand brand = model.getBrand();
            brandName = brand.getName();
            modelCode = model.getCode();
            modelMap.addAttribute("model", model);
            modelMap.addAttribute("brand", brand);
            breadcrumbs = List.of(
                    Breadcrumb.of("/", "Главная"),
                    Breadcrumb.of("/variants/" + variant.getId(), variant.getColorsLabel() + " " + sizeLabel(variant)),
                    Breadcrumb.current("Печать этикеток"));
        }

        modelMap.addAttribute("isAccessory", isAccessory);
        modelMap.addAttribute("brandName", brandName);
        modelMap.addAttribute("modelCode", modelCode);
        modelMap.addAttribute("variant", variant);
        modelMap.addAttribute("labelSize", labelSize);
        modelMap.addAttribute("qty", copies);
        modelMap.addAttribute("count", copies);
        modelMap.addAttribute("label", buildLabel(variant));
        modelMap.addAttribute("sizeLabel", sizeLabel(variant));

        double printableWidthMm = "30x20".equals(labelSize) ? 28.0 : 37.0;
        int moduleWidth = "30x20".equals(labelSize) ? 2 : 3;
        int widthPx = barcodeService.pngWidthPixels(variant.getBarcode(), moduleWidth, 0);
        if (widthPx / 8.0 > printableWidthMm) {
            moduleWidth = 2;
            widthPx = barcodeService.pngWidthPixels(variant.getBarcode(), moduleWidth, 0);
        }
        modelMap.addAttribute("barcodeModuleWidth", moduleWidth);
        modelMap.addAttribute("barcodeWidthMm", widthPx / 8.0);
        modelMap.addAttribute("breadcrumbs", breadcrumbs);
        return "variants/print-labels";
    }

    private String normalizeSize(String size) {
        return "30x20".equals(size) ? "30x20" : "40x30";
    }

    /**
     * История правок варианта для страницы: максимум 50 записей, свежие сверху.
     * Пользователь подтягивается join fetch — шаблон не трогает ленивые связи.
     */
    private List<VariantChangeRow> recentChanges(Long variantId) {
        return variantChangeRepository.findRecentWithUser(variantId).stream()
                .map(change -> new VariantChangeRow(
                        change.getId(),
                        change.getCreatedAt(),
                        change.getUser().getUsername(),
                        fieldLabel(change.getField()),
                        change.getOldValue(),
                        change.getNewValue(),
                        change.getReason()))
                .toList();
    }

    /** Человеческие названия полей: в шаблоне и в API используются одни и те же. */
    static String fieldLabel(String field) {
        return switch (field == null ? "" : field) {
            case "MODEL" -> "Модель и бренд";
            case "COLORS" -> "Цвет и тип отделки";
            case "SIZE" -> "Размер";
            case "ARCHIVED" -> "Архив";
            default -> field;
        };
    }

    static String sizeLabel(Variant variant) {
        if (variant.getSizeLens() == 0 && variant.getSizeBridge() == 0 && variant.getSizeTemple() == 0) return "";
        return variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple();
    }

    /** Подпись под штрихкодом: бренд, модель, цвет, размер. */
    /** Подпись под штрихкодом: универсальная для оправ и аксессуаров. */
    private String buildLabel(Variant variant) {
        if (variant.isAccessory()) {
            String brandName = variant.getBrand() != null ? variant.getBrand().getName() : "—";
            String typeName = variant.getAccessoryType() != null ? variant.getAccessoryType().getName() : "Аксессуар";
            return brandName + " " + typeName + " " + variant.getColorsLabel();
        }
        FrameModel model = variant.getFrameModel();
        String size = sizeLabel(variant);
        return model.getBrand().getName() + " " + model.getCode() + " " + variant.getColorsLabel()
                + (size.isBlank() ? "" : " " + size);
    }
}
