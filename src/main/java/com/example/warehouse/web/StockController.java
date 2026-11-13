package com.example.warehouse.web;

import com.example.warehouse.catalog.repository.StockReconciliationProjection;
import com.example.warehouse.web.dto.*;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.StockService;
import com.example.warehouse.service.ReceiveService;
import com.example.warehouse.service.VariantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;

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
    private final MaterialRepository materialRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockService stockService;
    private final ReceiveService receiveService;
    private final VariantService variantService;
    private final StockRepository stockRepository;

    @GetMapping("/receive")
    public String showReceivePage(ModelMap modelMap) {
        modelMap.addAttribute("brands", brandRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("colors", colorRepository.findAllByColorOrder().stream()
                .filter(color -> !color.isArchived())
                .map(color -> Map.of("id", color.getId(), "code", color.getCode(), "name", color.getName(),
                        "hex", color.getHex(), "colorGroup", color.getColorGroup().name())).toList());
        modelMap.addAttribute("colorFinishes", colorFinishRepository.findByActiveTrueOrderBySortOrderAscNameAsc().stream()
                .map(finish -> Map.of("id", finish.getId(), "name", finish.getName(),
                        "defaultFinish", finish.isDefaultFinish())).toList());
        modelMap.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        // ... внутри метода контроллера
        modelMap.addAttribute("materials", materialRepository.findByArchivedFalseOrderByNameAsc());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"), Breadcrumb.current("Приёмка на склад")));
        if (!modelMap.containsAttribute("receiveForm")) modelMap.addAttribute("receiveForm", new ReceiveForm());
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
    public String processReceive(@ModelAttribute ReceiveForm form,
                                 @RequestParam(required = false) Long existingColorId,
                                 @RequestParam(required = false) Integer qty,
                                 @RequestParam(required = false) Integer sizeLens,
                                 @RequestParam(required = false) Integer sizeBridge,
                                 @RequestParam(required = false) Integer sizeTemple,
                                 Authentication authentication,
                                 RedirectAttributes redirectAttributes) {
        // Backward compatibility for bookmarked/older receive forms and integration callers.
        if ((form.getColorIds() == null || form.getColorIds().isEmpty()) && existingColorId != null) {
            form.setColorIds(List.of(existingColorId.toString()));
            form.setFinishIds(List.of(""));
        }

        if ((form.getLineQty() == null || form.getLineQty().isEmpty()) && qty != null) {
            form.setLineQty(List.of(qty.toString()));
            form.setSizeLens(List.of(sizeLens == null ? "0" : sizeLens.toString()));
            form.setSizeBridge(List.of(sizeBridge == null ? "0" : sizeBridge.toString()));
            form.setSizeTemple(List.of(sizeTemple == null ? "0" : sizeTemple.toString()));
            boolean legacyNoSize = (sizeLens == null || sizeLens == 0)
                    && (sizeBridge == null || sizeBridge == 0) && (sizeTemple == null || sizeTemple == 0);
            form.setNoSize(List.of(Boolean.toString(legacyNoSize)));
        }
        try {
            ReceiveService.ReceiveResult result = receiveService.receive(form,
                    authentication == null ? "" : authentication.getName());
            redirectAttributes.addFlashAttribute("success", String.format(
                    "✅ Принято: %s %s (%d разм., всего %d шт.) в ячейку %s",
                    result.modelCode(), result.colorsLabel(), result.rows(), result.quantity(), result.locationCode()));
            redirectAttributes.addFlashAttribute("variantBarcode", result.barcode());
            redirectAttributes.addFlashAttribute("variantLabel", result.modelCode() + " " + result.colorsLabel());
            redirectAttributes.addFlashAttribute("qtyToPrint", result.quantity());
        } catch (IllegalArgumentException | IllegalStateException e) {
            log.warn("Приёмка отклонена: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addFlashAttribute("receiveForm", form);
        } catch (DataIntegrityViolationException e) {
            log.warn("Приёмка отклонена из-за конфликта данных", e);
            redirectAttributes.addFlashAttribute("error",
                    "Данные приёмки конфликтуют с уже существующей записью. Обновите страницу и повторите попытку.");
            redirectAttributes.addFlashAttribute("receiveForm", form);
        } catch (RuntimeException e) {
            log.error("Не удалось выполнить приёмку", e);
            redirectAttributes.addFlashAttribute("error",
                    "Не удалось выполнить приёмку. Данные не сохранены; проверьте форму и попробуйте ещё раз.");
            redirectAttributes.addFlashAttribute("receiveForm", form);
        }
        return "redirect:/stock/receive";
    }

    /**
     * Создание/получение штрихкода по явной кнопке в окне приёмки.
     * Карточка варианта создаётся для печати, но остаток и операции НЕ создаются:
     * они появятся только при нажатии «Принять на склад».
     */
    public record QuickVariantRequest(
            Long brandId,
            String newBrandName,
            Long existingModelId,
            String newModelCode,
            Long newModelMaterialId,
            Boolean newModelSunglasses,
            Long existingColorId,
            String newColorName,
            String newColorCode,
            Integer sizeLens,
            Integer sizeBridge,
            Integer sizeTemple,
            List<ColorSelection> colors
    ) {}

    public record ColorSelection(Long colorId, Long finishId, Integer position, String name,
                                 String code, String hex, String colorGroup) {}

    @PostMapping("/quick-variant")
    @ResponseBody
    public ResponseEntity<?> quickVariant(
            @RequestBody(required = false) QuickVariantRequest body,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String newBrandName,
            @RequestParam(required = false) Long existingModelId,
            @RequestParam(required = false) String newModelCode,
            @RequestParam(required = false) Long newModelMaterialId,
            @RequestParam(required = false) Boolean newModelSunglasses,
            @RequestParam(required = false) Long existingColorId,
            @RequestParam(required = false) String newColorName,
            @RequestParam(required = false) String newColorCode,
            @RequestParam(required = false) Long finishId,
            @RequestParam(required = false) List<String> colorIds,
            @RequestParam(required = false, defaultValue = "0") Integer lens,      // Оставляем для совместимости, если вдруг придут как param
            @RequestParam(required = false, defaultValue = "0") Integer bridge,
            @RequestParam(required = false, defaultValue = "0") Integer temple) {
        try {
            Long bId = body != null && body.brandId() != null ? body.brandId() : brandId;
            String reqNewBrandName = body != null && body.newBrandName() != null ? body.newBrandName() : newBrandName;
            Boolean isSunglasses = body != null && body.newModelSunglasses() != null ? body.newModelSunglasses() : newModelSunglasses;

            // Логика создания нового бренда
            if (reqNewBrandName != null && !reqNewBrandName.isBlank()) {
                String cleanName = reqNewBrandName.trim();
                Brand existingBrand = brandRepository.findByNameIgnoreCase(cleanName).orElse(null);
                if (existingBrand != null) {
                    bId = existingBrand.getId();
                    if (existingBrand.isArchived()) {
                        existingBrand.setArchived(false);
                        brandRepository.save(existingBrand);
                    }
                } else {
                    Brand newBrand = new Brand();
                    newBrand.setName(cleanName);
                    newBrand = brandRepository.save(newBrand);
                    bId = newBrand.getId();
                }
            }

            Long mId = body != null && body.existingModelId() != null ? body.existingModelId() : existingModelId;
            String mCode = body != null && body.newModelCode() != null ? body.newModelCode() : newModelCode;
            Long matId = body != null && body.newModelMaterialId() != null ? body.newModelMaterialId() : newModelMaterialId;

            // <--- ИСПРАВЛЕНИЕ: извлекаем размеры из JSON-тела (body), а не из @RequestParam
            int sizeLens = body != null && body.sizeLens() != null ? body.sizeLens() : (lens != null ? lens : 0);
            int sizeBridge = body != null && body.sizeBridge() != null ? body.sizeBridge() : (bridge != null ? bridge : 0);
            int sizeTemple = body != null && body.sizeTemple() != null ? body.sizeTemple() : (temple != null ? temple : 0);

            if (bId == null) {
                throw new IllegalArgumentException("Выберите бренд или укажите название нового");
            }
            if ((mId == null || mId <= 0) && (mCode == null || mCode.isBlank())) {
                throw new IllegalArgumentException("Выберите модель или укажите код новой модели");
            }

            List<ColorSelection> colorSelections = body != null && body.colors() != null && !body.colors().isEmpty()
                    ? body.colors() : requestColorSelections(existingColorId, newColorName, newColorCode, finishId, colorIds);
            List<VariantService.ColorChoice> choices = resolveColorChoices(colorSelections);

            // <--- ПЕРЕДАЁМ исправленные переменные размеров
            variantService.validateSize(sizeLens, sizeBridge, sizeTemple);

            FrameModel model = (mId != null && mId > 0)
                    ? variantService.requireModelOfBrand(mId, bId)
                    : variantService.findOrCreateModel(bId, mCode, null, matId, null, isSunglasses);

            // <--- ПЕРЕДАЁМ исправленные переменные размеров
            VariantService.CreateResult result = variantService.findOrCreate(model, choices, sizeLens, sizeBridge, sizeTemple);
            Variant variant = result.variant();

            String sizeLabel = sizeLens + "-" + sizeBridge + "-" + sizeTemple;
            String label = model.getBrand().getName() + " " + model.getCode() + " "
                    + variant.getColorsLabel() + " " + sizeLabel;
            String badge = switch (result.outcome()) {
                case CREATED -> "Новый вариант";
                case RESTORED -> "Возвращён из архива";
                case EXISTS -> "Вариант уже есть";
            };

            Map<String, Object> resp = new java.util.LinkedHashMap<>();
            resp.put("ok", true);
            resp.put("variantId", variant.getId());
            resp.put("barcode", variant.getBarcode());
            resp.put("label", label);
            resp.put("title", model.getBrand().getName() + " " + model.getCode());
            resp.put("subtitle", variant.getColorsLabel() + " · " + sizeLabel);
            resp.put("brandName", model.getBrand().getName());
            resp.put("modelCode", model.getCode());
            resp.put("modelId", model.getId());
            resp.put("colorName", variant.getColorsLabel());
            resp.put("sizeLens", sizeLens);
            resp.put("sizeBridge", sizeBridge);
            resp.put("sizeTemple", sizeTemple);
            resp.put("sizeLabel", sizeLabel);
            resp.put("outcome", result.outcome().name());
            resp.put("badge", badge);
            resp.put("isNew", result.outcome() == VariantService.Outcome.CREATED);
            resp.put("barcodeUrl", "/barcode/" + variant.getBarcode() + ".png");
            resp.put("printUrl", "/variants/" + variant.getId() + "/print");
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) {
            log.warn("Не удалось подготовить вариант для приёмки: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        } catch (RuntimeException e) {
            log.warn("Ошибка при подготовке варианта: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage() != null ? e.getMessage() : "Ошибка подготовки варианта"));
        }
    }

    private List<ColorSelection> requestColorSelections(Long colorId, String name, String code,
                                                         Long finishId, List<String> colorIds) {
        if (colorIds != null && !colorIds.isEmpty()) {
            List<ColorSelection> result = new ArrayList<>();
            for (int i = 0; i < colorIds.size(); i++) {
                String rawId = colorIds.get(i);
                Long parsedId = rawId == null || rawId.isBlank() ? null : Long.valueOf(rawId);
                result.add(new ColorSelection(parsedId, finishId, i, null, null, null, null));
            }
            return result;
        }
        return List.of(new ColorSelection(colorId, finishId, 0, name, code, null, null));
    }

    private List<VariantService.ColorChoice> receiveColorChoices(Long legacyColorId, String legacyName,
            String legacyCode, List<String> ids, List<Long> finishIds, List<Integer> positions,
            List<String> names, List<String> codes, List<String> hexes, List<String> groups) {
        List<ColorSelection> selections = new ArrayList<>();
        if (ids != null && !ids.isEmpty()) {
            for (int i = 0; i < ids.size(); i++) {
                String rawId = ids.get(i);
                Long parsedId = rawId == null || rawId.isBlank() ? null : Long.valueOf(rawId);
                selections.add(new ColorSelection(parsedId, at(finishIds, i), at(positions, i),
                        at(names, i), at(codes, i), at(hexes, i), at(groups, i)));
            }
        } else {
            selections.add(new ColorSelection(legacyColorId, null, 0, legacyName, legacyCode, null, null));
        }
        return resolveColorChoices(selections);
    }

    private <T> T at(List<T> values, int index) {
        return values != null && index < values.size() ? values.get(index) : null;
    }

    private List<VariantService.ColorChoice> resolveColorChoices(List<ColorSelection> selections) {
        if (selections == null || selections.isEmpty()) throw new IllegalArgumentException("Добавьте хотя бы один цвет");
        ColorFinish defaultFinish = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue()
                .orElseThrow(() -> new IllegalArgumentException("Не настроен тип цвета по умолчанию"));
        List<VariantService.ColorChoice> result = new ArrayList<>();
        for (int i = 0; i < selections.size(); i++) {
            ColorSelection selection = selections.get(i);
            Color color;
            if (selection.colorId() != null && selection.colorId() > 0) {
                color = colorRepository.findById(selection.colorId())
                        .orElseThrow(() -> new IllegalArgumentException("Цвет не найден"));
            } else {
                String name = selection.name() == null ? "" : selection.name().trim();
                String code = selection.code() == null ? "" : selection.code().trim().toUpperCase();
                if (name.isBlank() || code.isBlank()) throw new IllegalArgumentException("Укажите название и код нового цвета");
                color = colorRepository.findByName(name).orElseGet(() -> {
                    Color created = new Color();
                    created.setName(name);
                    created.setCode(code);
                    if (selection.hex() != null && selection.hex().matches("^#[0-9A-Fa-f]{6}$")) created.setHex(selection.hex());
                    if (selection.colorGroup() != null) {
                        try { created.setColorGroup(ColorGroup.valueOf(selection.colorGroup())); }
                        catch (IllegalArgumentException ignored) { throw new IllegalArgumentException("Выберите группу цвета"); }
                    }
                    return colorRepository.save(created);
                });
            }
            Long finishId = selection.finishId();
            ColorFinish finish = finishId == null ? defaultFinish : colorFinishRepository.findById(finishId)
                    .filter(ColorFinish::isActive).orElseThrow(() -> new IllegalArgumentException("Тип цвета не найден или отключён"));
            result.add(new VariantService.ColorChoice(color, finish,
                    selection.position() == null ? i : selection.position()));
        }
        VariantService.canonicalColorsKey(result);
        return result;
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

    // === ПЕРЕМЕЩЕНИЕ (TRANSFER) ===

    @GetMapping("/transfer")
    public String showTransferPage(ModelMap modelMap) {
        modelMap.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"), Breadcrumb.current("Перемещение товара")));
        // === КЛЮЧЕВАЯ СТРОКА: объект формы для th:object/th:field ===
        if (!modelMap.containsAttribute("transferForm")) {
            modelMap.addAttribute("transferForm", new TransferRequest());
        }
        return "stock/transfer";
    }

    @GetMapping("/api/transfer/cell-content")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(readOnly = true) // чтобы brand не упал по lazy
    public List<Map<String, Object>> getCellContent(@RequestParam Long locationId) {
        List<Stock> stocks = stockRepository.findPositiveByLocationIdWithVariant(locationId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Stock s : stocks) {
            Variant v = s.getVariant();
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("variantId", v.getId());
            map.put("barcode", v.getBarcode());
            map.put("modelCode", v.getFrameModel().getCode());
            map.put("modelName", v.getFrameModel().getBrand().getName() + " " + v.getFrameModel().getCode());
            map.put("colorsLabel", v.getColorsLabel());
            map.put("size", v.getSizeLens() + "-" + v.getSizeBridge() + "-" + v.getSizeTemple());
            map.put("qty", s.getQty());
            map.put("modelId", v.getFrameModel().getId());
            result.add(map);
        }
        return result;
    }

    @PostMapping("/transfer")
    public String processTransfer(@ModelAttribute TransferRequest form, Authentication authentication, RedirectAttributes redirectAttributes) {
        try {
            AppUser user = appUserRepository.findByUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));
            Location from = locationRepository.findById(form.getSourceLocationId())
                    .orElseThrow(() -> new IllegalArgumentException("Исходная ячейка не найдена"));
            Location to = locationRepository.findById(form.getTargetLocationId())
                    .orElseThrow(() -> new IllegalArgumentException("Целевая ячейка не найдена"));

            Operation op;
            if ("SWAP".equals(form.getMode())) {
                op = stockService.swapCells(from, to, user, form.getComment());
                redirectAttributes.addFlashAttribute("success",
                        String.format("✅ Ячейки %s и %s успешно поменяны местами", from.getCode(), to.getCode()));
            } else if ("WHOLE".equals(form.getMode())) {
                op = stockService.transferWholeCell(from, to, user, form.getComment());
                redirectAttributes.addFlashAttribute("success",
                        String.format("✅ Всё содержимое ячейки %s перемещено в %s", from.getCode(), to.getCode()));

            } else {
                // Используем новый метод с JOIN FETCH, чтобы избежать LazyInitializationException
                Variant variant = variantRepository.findByIdWithFrameModel(form.getVariantId())
                        .orElseThrow(() -> new IllegalArgumentException("Вариант не найден"));

                // Получаем код модели сразу, пока объект управляется Hibernate
                String modelCode = variant.getFrameModel().getCode();

                // Выполняем перемещение
                stockService.transferVariant(variant, from, to, form.getQty(), user, form.getComment());

                // Формируем сообщение уже из сохраненной переменной
                redirectAttributes.addFlashAttribute("success",
                        String.format("✅ Перемещено %d шт. %s из %s в %s",
                                form.getQty(), modelCode, from.getCode(), to.getCode()));
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            log.warn("Перемещение отклонено: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addFlashAttribute("transferForm", form);
        } catch (RuntimeException e) {
            log.error("Ошибка при перемещении", e);
            redirectAttributes.addFlashAttribute("error", "Не удалось выполнить перемещение. Попробуйте ещё раз.");
            redirectAttributes.addFlashAttribute("transferForm", form);
        }
        return "redirect:/stock/transfer";
    }
}
