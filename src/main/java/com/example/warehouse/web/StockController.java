package com.example.warehouse.web;

import com.example.warehouse.catalog.repository.StockReconciliationProjection;
import com.example.warehouse.web.dto.ReconciliationRowDto;
import java.util.ArrayList;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.StockService;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.CellInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/stock")
@RequiredArgsConstructor
@Slf4j
public class StockController {

    private final VariantRepository variantRepository;
    private final LocationRepository locationRepository;
    private final AppUserRepository appUserRepository;
    private final FrameModelRepository frameModelRepository;
    private final BrandRepository brandRepository;
    private final ColorRepository colorRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockService stockService;

    @GetMapping("/receive")
    public String showReceivePage(ModelMap modelMap) {
        modelMap.addAttribute("brands", brandRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("colors", colorRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Приёмка на склад")));
        return "stock/receive";
    }

    @GetMapping("/cells")
    @ResponseBody
    public List<CellInfo> getCells(
            @RequestParam Long warehouseId,
            @RequestParam String rackCode,
            @RequestParam Integer shelfNumber,
            @RequestParam(required = false) Long existingModelId) { // <-- ИЗМЕНЕНО ЗДЕСЬ

        log.info("AJAX getCells: warehouseId={}, rackCode='{}', shelfNumber={}, modelId={}",
                warehouseId, rackCode, shelfNumber, existingModelId);

        List<Location> cells = locationRepository.findByWarehouseAndRackAndShelf(warehouseId, rackCode, shelfNumber);

        FrameModel targetModel = null;
        if (existingModelId != null && existingModelId > 0) {
            targetModel = frameModelRepository.findById(existingModelId).orElse(null);
        }

        final FrameModel finalTargetModel = targetModel;

        return cells.stream().map(cell -> {
            int totalQty = cell.getTotalQty();
            if (totalQty == 0) {
                return new CellInfo(cell.getId(), cell.getCode(), "EMPTY", null, 0);
            } else {
                String cellModelName = null;
                boolean isSameModel = false;

                if (!cell.getStocks().isEmpty()) {
                    Stock firstStock = cell.getStocks().get(0);
                    cellModelName = firstStock.getVariant().getFrameModel().getCode();
                    if (finalTargetModel != null && finalTargetModel.getId().equals(firstStock.getVariant().getFrameModel().getId())) {
                        isSameModel = true;
                    }
                }
                String status = isSameModel ? "SAME_MODEL" : "OTHER_MODEL";
                return new CellInfo(cell.getId(), cell.getCode(), status, cellModelName, totalQty);
            }
        }).collect(java.util.stream.Collectors.toList());
    }

    @PostMapping("/receive")
    public String processReceive(@RequestParam Long brandId,
                                 @RequestParam(required = false) Long existingModelId,
                                 @RequestParam(required = false) String newModelCode,
                                 @RequestParam(required = false) Long existingColorId,
                                 @RequestParam(required = false) String newColorName,
                                 @RequestParam(required = false) String newColorCode,
                                 @RequestParam(defaultValue = "0") int sizeLens,
                                 @RequestParam(defaultValue = "0") int sizeBridge,
                                 @RequestParam(defaultValue = "0") int sizeTemple,
                                 @RequestParam int qty,
                                 @RequestParam Long locationId,
                                 @RequestParam(required = false) String comment,
                                 RedirectAttributes redirectAttributes) {
        try {
            // 1. МОДЕЛЬ: ищем строго по паре (бренд + код)
            FrameModel model;
            if (existingModelId != null && existingModelId > 0) {
                model = frameModelRepository.findById(existingModelId)
                        .orElseThrow(() -> new RuntimeException("Модель не найдена"));
                // Проверка: модель должна принадлежать выбранному бренду
                if (!model.getBrand().getId().equals(brandId)) {
                    throw new RuntimeException("Модель не принадлежит выбранному бренду");
                }
            } else if (newModelCode != null && !newModelCode.isBlank()) {
                String code = newModelCode.trim().toUpperCase();
                // Ищем модель ТОЛЬКО в рамках выбранного бренда
                model = frameModelRepository.findByBrandIdAndCode(brandId, code).orElseGet(() -> {
                    Brand brand = brandRepository.findById(brandId).orElseThrow();
                    FrameModel newModel = new FrameModel();
                    newModel.setBrand(brand);
                    newModel.setCode(code);
                    return frameModelRepository.save(newModel);
                });
            } else {
                throw new RuntimeException("Выберите модель или укажите код новой");
            }

            // 2. ЦВЕТ
            Color color;
            if (existingColorId != null && existingColorId > 0) {
                color = colorRepository.findById(existingColorId)
                        .orElseThrow(() -> new RuntimeException("Цвет не найден"));
            } else if (newColorName != null && !newColorName.isBlank()) {
                String code = (newColorCode != null && !newColorCode.isBlank())
                        ? newColorCode.trim().toUpperCase()
                        : newColorName.trim().toUpperCase();
                color = colorRepository.findByName(newColorName.trim()).orElseGet(() -> {
                    Color newColor = new Color();
                    newColor.setName(newColorName.trim());
                    newColor.setCode(code);
                    return colorRepository.save(newColor);
                });
            } else {
                throw new RuntimeException("Выберите цвет или укажите название нового");
            }

            // 3. ВАРИАНТ
            Variant variant = variantRepository.findByFrameModelAndColorAndSize(
                            model, color, sizeLens, sizeBridge, sizeTemple)
                    .orElseGet(() -> {
                        Variant newVariant = new Variant();
                        newVariant.setFrameModel(model);
                        newVariant.setColor(color);
                        newVariant.setSizeLens(sizeLens);
                        newVariant.setSizeBridge(sizeBridge);
                        newVariant.setSizeTemple(sizeTemple);
                        newVariant.setBarcode(String.valueOf(variantRepository.getNextVariantBarcodeSeq()));
                        return variantRepository.save(newVariant);
                    });

            // 4. ЯЧЕЙКА И ПОЛЬЗОВАТЕЛЬ
            Location location = locationRepository.findById(locationId)
                    .orElseThrow(() -> new RuntimeException("Ячейка не найдена"));
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            AppUser user = appUserRepository.findByUsername(auth.getName())
                    .orElseThrow(() -> new RuntimeException("Пользователь не найден"));

            // 5. ПРИЁМКА
            stockService.receiveStock(variant, location, qty, user, comment);

            log.info("Принято: {} шт. {} {} в ячейку {}", qty, model.getCode(), color.getName(), location.getCode());

            redirectAttributes.addFlashAttribute("success",
                    String.format("✅ Принято: %s %s (%s) — %d шт. в ячейку %s",
                            model.getCode(), color.getName(), variant.getBarcode(), qty, location.getCode()));
            redirectAttributes.addFlashAttribute("variantBarcode", variant.getBarcode());
            redirectAttributes.addFlashAttribute("variantLabel", model.getCode() + " " + color.getName());
            redirectAttributes.addFlashAttribute("qtyToPrint", qty);

        } catch (Exception e) {
            log.error("Ошибка при приёмке", e);
            redirectAttributes.addFlashAttribute("error", "Ошибка: " + e.getMessage());
            redirectAttributes.addFlashAttribute("brandId", brandId);
            redirectAttributes.addFlashAttribute("existingModelId", existingModelId);
            redirectAttributes.addFlashAttribute("newModelCode", newModelCode);
            redirectAttributes.addFlashAttribute("existingColorId", existingColorId);
            redirectAttributes.addFlashAttribute("newColorName", newColorName);
            redirectAttributes.addFlashAttribute("newColorCode", newColorCode);
            redirectAttributes.addFlashAttribute("qty", qty);
            redirectAttributes.addFlashAttribute("comment", comment);
        }

        return "redirect:/stock/receive";
    }

    @GetMapping("/racks")
    @ResponseBody
    public List<String> getRacks(@RequestParam Long warehouseId) {
        return locationRepository.findDistinctRackCodesByWarehouseId(warehouseId);
    }

    @GetMapping("/shelves")
    @ResponseBody
    public List<Integer> getShelves(@RequestParam Long warehouseId, @RequestParam String rackCode) {
        return locationRepository.findDistinctShelfNumbersByWarehouseAndRack(warehouseId, rackCode);
    }

    // Получить модели бренда (для приёмки)
    @GetMapping("/models")
    @ResponseBody
    public List<FrameModel> getModelsByBrand(@RequestParam Long brandId) {
        return frameModelRepository.findByBrandIdAndArchivedFalseOrderByCode(brandId);
    }

    @GetMapping("/recommended-cell")
    @ResponseBody
    public Map<String, Object> getRecommendedCell(@RequestParam Long brandId,
                                                  @RequestParam Long modelId) {
        try {
            FrameModel model = frameModelRepository.findById(modelId).orElse(null);
            if (model != null && model.getBrand().getId().equals(brandId)) {
                Location rec = stockService.findRecommendedCell(model, null).orElse(null);
                if (rec != null) {
                    return Map.of("id", rec.getId(), "code", rec.getCode());
                }
            }
        } catch (Exception e) {
            log.error("Ошибка поиска рекомендуемой ячейки", e);
        }
        return Map.of();
    }

    /**
     * Печать этикеток после приёмки. Штрихкод — картинка (/barcode/{code}.png),
     * размер этикетки выбирается (40x30 или 30x20 мм), см. variants/print-labels.html.
     */
    @GetMapping("/print-labels")
    public String showPrintLabels(@RequestParam String barcode,
                                  @RequestParam String label,
                                  @RequestParam int qty,
                                  @RequestParam(defaultValue = "40x30") String size,
                                  ModelMap modelMap) {
        modelMap.addAttribute("barcode", barcode);
        modelMap.addAttribute("label", label);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Печать этикеток")));
        modelMap.addAttribute("qty", Math.min(Math.max(qty, 1), 500));
        modelMap.addAttribute("labelSize", "30x20".equals(size) ? "30x20" : "40x30");
        return "stock/print-labels";
    }

    @GetMapping("/reconciliation")
    public String showReconciliation(ModelMap modelMap) {
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Сверка остатков")));
        List<StockReconciliationProjection> discrepancies = stockService.checkDiscrepancies();
        List<ReconciliationRowDto> rows = new ArrayList<>();
        for (StockReconciliationProjection p : discrepancies) {
            Variant v = p.getVariantId() != null ? variantRepository.findById(p.getVariantId()).orElse(null) : null;
            Location l = p.getLocationId() != null ? locationRepository.findById(p.getLocationId()).orElse(null) : null;
            int stockQty = p.getStockQty() != null ? p.getStockQty() : 0;
            int movementsSum = p.getMovementsSum() != null ? p.getMovementsSum() : 0;
            rows.add(new ReconciliationRowDto(v, l, stockQty, movementsSum, stockQty - movementsSum));
        }
        modelMap.addAttribute("discrepancies", rows);
        return "stock/reconciliation";
    }
}