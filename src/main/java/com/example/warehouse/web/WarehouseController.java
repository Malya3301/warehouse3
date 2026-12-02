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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.ArrayList;
import java.util.Locale;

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
    private final TransactionTemplate transactionTemplate;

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
                    .filter(value -> !value.isArchived())
                    .orElseThrow(() -> new IllegalArgumentException("Ячейка не найдена"));

            if (!location.getWarehouse().getId().equals(warehouseId)) {
                throw new IllegalArgumentException("Ячейка не принадлежит этому складу");
            }

            AppUser currentUser = appUserRepository.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));

            stockService.clearCell(location, currentUser, "Очистка ячейки " + location.getCode());

            log.info("Ячейка {} очищена пользователем {}", location.getCode(), currentUser.getUsername());
            redirectAttributes.addFlashAttribute("success", "Ячейка " + location.getCode() + " успешно очищена");

        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            log.error("Ошибка при очистке ячейки", e);
            redirectAttributes.addFlashAttribute("error", "Не удалось очистить ячейку. Проверьте остаток и повторите.");
        }
        return "redirect:/warehouses/" + warehouseId;
    }

    // Создание стеллажа с полками и ячейками
    @PostMapping("/{warehouseId}/racks")
    public String addRack(@PathVariable Long warehouseId,
                          @RequestParam String rackCode,
                          @RequestParam(defaultValue = "4") String shelvesCount,
                          RedirectAttributes redirectAttributes) {
        String code = rackCode.trim().toUpperCase(Locale.ROOT);
        if (!code.matches("[\\p{L}0-9]{1,2}")) {
            redirectAttributes.addFlashAttribute("error", "Код стеллажа должен состоять из одной или двух букв или цифр.");
            return "redirect:/warehouses/" + warehouseId;
        }
        if (!shelvesCount.matches("10|[1-9]")) {
            redirectAttributes.addFlashAttribute("error", "Укажите от 1 до 10 полок.");
            return "redirect:/warehouses/" + warehouseId;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Warehouse warehouse = warehouseRepository.findById(warehouseId)
                        .orElseThrow(() -> new IllegalArgumentException("Склад не найден."));
                if (locationRepository.existsByRackCodeIgnoreCase(code)) {
                    throw new IllegalArgumentException("Стеллаж с кодом " + code + " уже есть. Укажите другой код.");
                }
                List<Location> cells = new ArrayList<>();
                for (int shelf = 1; shelf <= Integer.parseInt(shelvesCount); shelf++) {
                    for (int cell = 1; cell <= 6; cell++) {
                        Location location = new Location();
                        location.setWarehouse(warehouse);
                        location.setRackCode(code);
                        location.setShelfNumber(shelf);
                        location.setCellNumber(cell);
                        location.setCode(code + "-" + shelf + "-" + cell);
                        location.setType("SHELF");
                        location.setBarcode(String.valueOf(locationRepository.nextBarcodeSequence()));
                        cells.add(location);
                    }
                }
                locationRepository.saveAll(cells);
            });
            redirectAttributes.addFlashAttribute("success", "Стеллаж " + code + " создан");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            log.warn("Конфликт при создании стеллажа {}", code, ex);
            redirectAttributes.addFlashAttribute("error", "Ячейки с этим кодом уже существуют. Укажите другой код.");
        }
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
