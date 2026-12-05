package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.List;
import com.example.warehouse.service.StockService;
import com.example.warehouse.web.dto.Breadcrumb;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.dao.DataIntegrityViolationException;
import com.example.warehouse.service.WarehouseLayoutService;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Controller
@RequestMapping("/warehouses")
@RequiredArgsConstructor
@Slf4j
public class WarehouseController {

    private final WarehouseRepository warehouseRepository;
    private final LocationRepository locationRepository;
    private final StockService stockService;
    private final AppUserRepository appUserRepository;
    private final WarehouseLayoutService layout;

    // Список складов
    @GetMapping
    public String index(ModelMap modelMap) {
        modelMap.addAttribute("warehouses", warehouseRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Склады")));
        return "warehouses/index";
    }

    // Страница склада с визуализацией стеллажей и ячеек
    @GetMapping("/{warehouseId}")
    public String showWarehouse(@PathVariable Long warehouseId, ModelMap modelMap) {
        Warehouse warehouse = warehouseRepository.findById(warehouseId).filter(w -> !w.isArchived()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        modelMap.addAttribute("warehouse", warehouse);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/warehouses", "Склады"),
                Breadcrumb.current(warehouse.getName())));

        // Получаем все ячейки склада, сгруппированные по стеллажам и полкам
        List<Location> allCells = locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(warehouseId);
        modelMap.addAttribute("samplePlaces", allCells.stream().filter(l -> l.getRackCode() == null).toList());

        // Группируем ячейки для отображения
        var racks = groupCellsByRack(allCells);
        var widths = new java.util.HashMap<String, Integer>();
        var heights = new java.util.HashMap<String, Integer>();
        racks.forEach((code, shelves) -> shelves.forEach((number, cells) -> {
            heights.merge(code, number, Integer::max);
            cells.sort(java.util.Comparator.comparing(Location::getCellNumber));
            widths.merge(code, cells.get(cells.size() - 1).getCellNumber(), Integer::max);
        }));
        modelMap.addAttribute("racks", racks);
        modelMap.addAttribute("rackWidths", widths);
        modelMap.addAttribute("rackHeights", heights);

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

    @PostMapping
    public String createWarehouse(@RequestParam String name, @RequestParam(defaultValue = "WAREHOUSE") String type, RedirectAttributes flash) {
        return change(() -> layout.saveWarehouse(null, name, type), "Склад добавлен.", "/warehouses", flash);
    }

    @PostMapping("/{id}/edit")
    public String rename(@PathVariable long id, @RequestParam String name, RedirectAttributes flash) {
        return change(() -> layout.saveWarehouse(id, name, null), "Название сохранено.", "/warehouses/" + id, flash);
    }

    @PostMapping("/{id}/archive")
    public String archive(@PathVariable long id, RedirectAttributes flash) {
        return change(() -> layout.archiveWarehouse(id), "Склад в архиве.", "/warehouses", flash);
    }

    @PostMapping({"/{id}/racks", "/{id}/racks/{original}/edit"})
    public String saveRack(@PathVariable long id, @PathVariable(required = false) String original,
                           @RequestParam String rackCode, @RequestParam(defaultValue = "4") String shelvesCount,
                           @RequestParam(defaultValue = "6") String cellsCount, RedirectAttributes flash) {
        return change(() -> layout.saveRack(id, original, rackCode, dimension(shelvesCount), dimension(cellsCount)),
                "Планировка стеллажа сохранена.", "/warehouses/" + id, flash);
    }

    private int dimension(String value) {
        if (!value.matches("[0-9]{1,2}")) throw new IllegalArgumentException("Введите целое число полок и ячеек.");
        return Integer.parseInt(value);
    }

    @PostMapping("/{id}/racks/{rack}/archive")
    public String archiveRack(@PathVariable long id, @PathVariable String rack, RedirectAttributes flash) {
        return change(() -> layout.archiveRack(id, rack), "Стеллаж в архиве.", "/warehouses/" + id, flash);
    }

    @PostMapping("/{id}/sample-places")
    public String addSamplePlace(@PathVariable long id, @RequestParam String name, RedirectAttributes flash) {
        return change(() -> layout.addSamplePlace(id, name), "Место хранения добавлено.", "/warehouses/" + id, flash);
    }

    private String change(Runnable action, String message, String path, RedirectAttributes flash) {
        try {
            action.run();
            flash.addFlashAttribute("success", message);
        } catch (IllegalArgumentException ex) {
            flash.addFlashAttribute("error", ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            flash.addFlashAttribute("error", "Такой код уже занят. Выберите другой.");
        }
        return "redirect:" + path;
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
