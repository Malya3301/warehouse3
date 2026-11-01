package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.example.warehouse.catalog.Stock;
import com.example.warehouse.catalog.repository.StockRepository;
import java.util.List;
import com.example.warehouse.service.StockService;
import com.example.warehouse.web.dto.Breadcrumb;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;

@Controller
@RequestMapping("/warehouses")
@RequiredArgsConstructor
@Slf4j
public class WarehouseController {

    private final WarehouseRepository warehouseRepository;
    private final LocationRepository locationRepository;
    private final VariantRepository variantRepository;
    private final StockRepository stockRepository;
    private final StockService stockService;
    private final AppUserRepository appUserRepository;

    // Список складов
    @GetMapping
    public String index(ModelMap modelMap) {
        modelMap.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Склады")));
        return "warehouses/index";
    }

    // Страница склада с визуализацией стеллажей и ячеек
    @GetMapping("/{warehouseId}")
    public String showWarehouse(@PathVariable Long warehouseId, ModelMap modelMap) {
        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElseThrow();
        modelMap.addAttribute("warehouse", warehouse);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/warehouses", "Склады"),
                Breadcrumb.current(warehouse.getName())));

        // Получаем все ячейки склада, сгруппированные по стеллажам и полкам
        List<Location> allCells = locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(warehouseId);
        modelMap.addAttribute("allCells", allCells);

        // Группируем ячейки для отображения
        modelMap.addAttribute("racks", groupCellsByRack(allCells));

        return "warehouses/show";
    }

    @PostMapping("/{warehouseId}/cells/{cellId}/clear")
    public String clearCell(@PathVariable Long warehouseId,
                            @PathVariable Long cellId,
                            @AuthenticationPrincipal UserDetails userDetails,
                            RedirectAttributes redirectAttributes) {
        try {
            Location location = locationRepository.findById(cellId)
                    .orElseThrow(() -> new RuntimeException("Ячейка не найдена"));

            if (!location.getWarehouse().getId().equals(warehouseId)) {
                throw new RuntimeException("Ячейка не принадлежит этому складу");
            }

            AppUser currentUser = appUserRepository.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new RuntimeException("Пользователь не найден"));

            StockService.OperationWithWarning cleared = stockService.clearCell(location, currentUser, "Очистка ячейки " + location.getCode());

            log.info("Ячейка {} очищена пользователем {}", location.getCode(), currentUser.getUsername());
            redirectAttributes.addFlashAttribute("success", "Ячейка " + location.getCode() + " успешно очищена");
            if (cleared.warning() != null) redirectAttributes.addFlashAttribute("warning", cleared.warning());

        } catch (Exception e) {
            log.error("Ошибка при очистке ячейки", e);
            redirectAttributes.addFlashAttribute("error", "Ошибка: " + e.getMessage());
        }
        return "redirect:/warehouses/" + warehouseId;
    }

    // Создание стеллажа с полками и ячейками
    @PostMapping("/{warehouseId}/racks")
    public String addRack(@PathVariable Long warehouseId,
                          @RequestParam String rackCode,
                          @RequestParam(defaultValue = "4") int shelvesCount,
                          RedirectAttributes redirectAttributes) {

        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElseThrow();

        // Создаем полки и ячейки
        for (int shelf = 1; shelf <= shelvesCount; shelf++) {
            for (int cell = 1; cell <= 6; cell++) {
                Location location = new Location();
                location.setWarehouse(warehouse);
                location.setRackCode(rackCode.toUpperCase());
                location.setShelfNumber(shelf);
                location.setCellNumber(cell);
                location.setCode(rackCode.toUpperCase() + "-" + shelf + "-" + cell);
                location.setType("SHELF");
                // Штрихкод ячейки (2xxxxxxx) берётся из sequence: у новой ячейки он есть сразу (шаг 8).
                location.setBarcode(String.valueOf(locationRepository.nextBarcodeSequence()));
                locationRepository.save(location);
            }
        }

        log.info("Создан стеллаж {} с {} полками на складе {}", rackCode, shelvesCount, warehouse.getName());
        redirectAttributes.addFlashAttribute("success", "Стеллаж " + rackCode.toUpperCase() + " создан");
        return "redirect:/warehouses/" + warehouseId;
    }

    // Группировка ячеек по стеллажам и полкам
    private java.util.Map<String, java.util.Map<Integer, List<Location>>> groupCellsByRack(List<Location> cells) {
        java.util.Map<String, java.util.Map<Integer, List<Location>>> racks = new java.util.TreeMap<>();

        for (Location cell : cells) {
            if (cell.getRackCode() != null && cell.getCellNumber() != null && cell.getCellNumber() > 0) {
                racks.computeIfAbsent(cell.getRackCode(), k -> new java.util.TreeMap<>())
                        .computeIfAbsent(cell.getShelfNumber(), k -> new java.util.ArrayList<>())
                        .add(cell);
            }
        }

        return racks;
    }
}
