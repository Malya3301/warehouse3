package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.VariantCellStock;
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

    @GetMapping("/{id}")
    public String showVariant(@PathVariable Long id, ModelMap modelMap) {
        Variant variant = variantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Вариант не найден"));

        FrameModel model = variant.getFrameModel();
        Brand brand = model.getBrand();

        List<Stock> stocks = stockRepository.findByVariantId(id);

        // Остаток по ячейкам: склад/стеллаж/полка/ячейка, кроме чемоданов и витрины
        List<VariantCellStock> cells = new ArrayList<>();
        List<VariantCellStock> suitcases = new ArrayList<>();
        int availableQty = 0;
        int suitcaseQty = 0;

        for (Stock s : stocks) {
            if (s.getQty() == 0) {
                continue;
            }
            Location loc = s.getLocation();
            String warehouseName = loc.getWarehouse() != null ? loc.getWarehouse().getName() : "";
            String type = loc.getType() == null ? "" : loc.getType();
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

        // Потребность по заказам магазинов (активные статусы: DRAFT, CONFIRMED)
        int demandQty = storeOrderItemRepository.sumQtyInActiveOrders(id);
        List<StoreOrderItem> activeOrders = storeOrderItemRepository.findActiveByVariantId(id);

        // Последние движения
        List<Movement> movements = movementRepository.findByVariantIdOrderByOperationCreatedAtDesc(id);
        List<Movement> lastMovements = movements.size() > 20 ? movements.subList(0, 20) : movements;

        modelMap.addAttribute("variant", variant);
        modelMap.addAttribute("model", model);
        modelMap.addAttribute("brand", brand);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries/brands/" + brand.getId() + "/models", brand.getName()),
                Breadcrumb.of("/dictionaries/models/" + model.getId() + "/variants", "Модель " + model.getCode()),
                Breadcrumb.current(variant.getColor().getName() + " " + variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple())));
        modelMap.addAttribute("cells", cells);
        modelMap.addAttribute("suitcases", suitcases);
        modelMap.addAttribute("availableQty", availableQty);
        modelMap.addAttribute("suitcaseQty", suitcaseQty);
        modelMap.addAttribute("totalQty", availableQty + suitcaseQty);
        modelMap.addAttribute("demandQty", demandQty);
        modelMap.addAttribute("activeOrders", activeOrders);
        modelMap.addAttribute("lastMovements", lastMovements);
        modelMap.addAttribute("sizeLabel", variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple());
        return "variants/show";
    }

    /**
     * Страница печати этикеток для варианта. Открывается в новой вкладке.
     * Размер этикетки настраивается: 40x30 или 30x20 мм (принтер Xprinter XP-385B, 203 dpi).
     */
    @GetMapping("/{id}/print")
    public String printLabels(@PathVariable Long id,
                              @RequestParam(defaultValue = "40x30") String size,
                              @RequestParam(defaultValue = "1") int qty,
                              ModelMap modelMap) {
        Variant variant = variantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Вариант не найден"));

        String labelSize = normalizeSize(size);
        int copies = Math.min(Math.max(qty, 1), 500);

        FrameModel model = variant.getFrameModel();
        modelMap.addAttribute("variant", variant);
        modelMap.addAttribute("model", model);
        modelMap.addAttribute("brand", model.getBrand());
        modelMap.addAttribute("labelSize", labelSize);
        modelMap.addAttribute("qty", copies);
        modelMap.addAttribute("label", buildLabel(variant));
        modelMap.addAttribute("sizeLabel", variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/variants/" + variant.getId(), variant.getColor().getName() + " " + variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple()),
                Breadcrumb.current("Печать этикеток")));
        return "variants/print-labels";
    }

    private String normalizeSize(String size) {
        return "30x20".equals(size) ? "30x20" : "40x30";
    }

    /** Подпись под штрихкодом: бренд, модель, цвет, размер. */
    private String buildLabel(Variant variant) {
        FrameModel model = variant.getFrameModel();
        return model.getBrand().getName() + " " + model.getCode() + " "
                + variant.getColor().getName() + " "
                + variant.getSizeLens() + "-" + variant.getSizeBridge() + "-" + variant.getSizeTemple();
    }
}
