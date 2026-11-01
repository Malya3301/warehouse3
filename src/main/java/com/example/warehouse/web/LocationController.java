package com.example.warehouse.web;

import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Movement;
import com.example.warehouse.catalog.Stock;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.MovementRepository;
import com.example.warehouse.catalog.repository.StockRepository;
import com.example.warehouse.catalog.repository.WarehouseRepository;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.LocationLabel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.example.warehouse.service.StockService;
import com.example.warehouse.catalog.repository.AppUserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Страница ячейки: что и сколько в ней лежит (шаг 4 — строки обзора склада кликабельны),
 * штрихкод ячейки и печать этикеток (шаг 8).
 */
@Controller
@RequestMapping("/locations")
@RequiredArgsConstructor
@Slf4j
public class LocationController {

    private final LocationRepository locationRepository;
    private final StockRepository stockRepository;
    private final MovementRepository movementRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockService stockService;

    /**
     * Список ячеек склада для выбора на странице печати этикеток и в приёмке.
     * Проекция DTO — в шаблоне не читаются ленивые связи (избегаем N+1 и LazyInitializationException).
     */
    @GetMapping("/api/cells")
    @ResponseBody
    public List<LocationLabel> cells(@RequestParam Long warehouseId,
                                     @RequestParam(required = false) String rackCode,
                                     @RequestParam(required = false) Integer shelfNumber) {
        List<Location> all = locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(warehouseId);
        List<LocationLabel> result = new ArrayList<>();
        for (Location l : all) {
            if (!"SHELF".equals(l.getType())) {
                continue;
            }
            if (rackCode != null && !rackCode.isBlank() && !rackCode.equalsIgnoreCase(l.getRackCode())) {
                continue;
            }
            if (shelfNumber != null && !shelfNumber.equals(l.getShelfNumber())) {
                continue;
            }
            result.add(new LocationLabel(l.getId(), l.getCode(), l.getBarcode()));
        }
        return result;
    }

    /**
     * Поиск ячейки по отсканированному штрихкоду (2xxxxxxx) для приёмки и выгрузки.
     * Ответ всегда 200 с полем found: ненайденный код — не ошибка сервера, а понятный ответ.
     */
    @GetMapping("/api/by-barcode/{code}")
    @ResponseBody
    public Map<String, Object> byBarcode(@PathVariable String code) {
        Map<String, Object> notFound = new LinkedHashMap<>();
        notFound.put("found", false);

        Location location = (code == null ? null : locationRepository.findByBarcode(code.trim()).orElse(null));
        if (location == null) {
            return notFound;
        }
        if (location.isArchived()) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("found", false);
            response.put("message", "Ячейка " + location.getCode() + " в архиве.");
            return response;
        }
        if (!"SHELF".equals(location.getType())) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("found", false);
            response.put("message", "Код не относится к ячейке склада.");
            return response;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("found", true);
        response.put("id", location.getId());
        response.put("code", location.getCode());
        response.put("warehouseId", location.getWarehouse().getId());
        response.put("warehouseName", location.getWarehouse().getName());
        response.put("rackCode", location.getRackCode());
        response.put("shelfNumber", location.getShelfNumber());
        response.put("cellNumber", location.getCellNumber());
        return response;
    }

    /**
     * Страница печати этикеток ячеек (шаг 8).
     *
     * Выбор этикеток: одна ячейка (cellId), вся полка (rackCode + shelfNumber), весь стеллаж
     * (rackCode), весь склад (warehouseId) или несколько выбранных галочками (ids).
     * На этикетке — только штрихкод картинкой и крупное название ячейки: ничего изменяемого.
     */
    @GetMapping("/labels")
    public String labels(@RequestParam(required = false) Long warehouseId,
                         @RequestParam(required = false) Long cellId,
                         @RequestParam(required = false) String rackCode,
                         @RequestParam(required = false) Integer shelfNumber,
                         @RequestParam(required = false) List<Long> ids,
                         @RequestParam(defaultValue = "40x30") String size,
                         ModelMap modelMap) {

        String labelSize = "30x20".equals(size) ? "30x20" : "40x30";
        boolean isSmall = "30x20".equals(labelSize);

        // Ничего не выбрано — показываем страницу выбора (склад, стеллаж, полка, галочки).
        boolean anySelection = cellId != null || (ids != null && !ids.isEmpty())
                || (rackCode != null && !rackCode.isBlank()) || warehouseId != null;
        if (!anySelection) {
            modelMap.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
            modelMap.addAttribute("labelSize", labelSize);
            modelMap.addAttribute("isSmall", isSmall);
            modelMap.addAttribute("breadcrumbs", List.of(
                    Breadcrumb.of("/", "Главная"),
                    Breadcrumb.of("/warehouses", "Склады"),
                    Breadcrumb.current("Печать штрихкодов ячеек")));
            return "locations/labels";
        }

        List<Location> selected = new ArrayList<>();

        if (cellId != null) {
            locationRepository.findById(cellId)
                    .filter(l -> !l.isArchived() && "SHELF".equals(l.getType()))
                    .ifPresent(selected::add);
        } else if (ids != null && !ids.isEmpty()) {
            for (Location l : locationRepository.findAllById(ids)) {
                if (!l.isArchived() && "SHELF".equals(l.getType())) {
                    selected.add(l);
                }
            }
        } else if (rackCode != null && !rackCode.isBlank()) {
            // Весь стеллаж или одна полка: ячейки берём со склада целиком и фильтруем в памяти,
            // чтобы не добавлять запросы в репозиторий (данных мало, это страница настройки печати).
            Long wid = warehouseId;
            if (wid == null) {
                modelMap.addAttribute("error", "Не указан склад для печати этикеток.");
                modelMap.addAttribute("labels", List.of());
                return "locations/print-labels";
            }
            for (Location l : locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(wid)) {
                if (!"SHELF".equals(l.getType())) {
                    continue;
                }
                if (!rackCode.equalsIgnoreCase(l.getRackCode())) {
                    continue;
                }
                if (shelfNumber != null && !shelfNumber.equals(l.getShelfNumber())) {
                    continue;
                }
                selected.add(l);
            }
        } else if (warehouseId != null) {
            for (Location l : locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(warehouseId)) {
                if ("SHELF".equals(l.getType())) {
                    selected.add(l);
                }
            }
        }

        // Порядок этикеток — по названию ячейки: печатать и клеить удобнее по порядку.
        selected.sort(java.util.Comparator.comparing(Location::getCode, java.util.Comparator.nullsLast(String::compareTo)));

        modelMap.addAttribute("labels", selected.stream()
                .map(l -> new LocationLabel(l.getId(), l.getCode(), l.getBarcode()))
                .toList());
        modelMap.addAttribute("labelSize", labelSize);
        modelMap.addAttribute("isSmall", isSmall);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/warehouses", "Склады"),
                Breadcrumb.current("Печать штрихкодов ячеек")));
        return "locations/print-labels";
    }

    @GetMapping("/{id}")
    public String show(@PathVariable Long id, ModelMap modelMap) {
        Location location = locationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ячейка не найдена"));

        List<Stock> stocks = stockRepository.findPositiveByLocationId(id);
        List<Movement> movements = movementRepository.findByLocationIdOrderByOperationCreatedAtDesc(id);
        List<Movement> lastMovements = movements.size() > 20 ? movements.subList(0, 20) : movements;

        modelMap.addAttribute("location", location);
        modelMap.addAttribute("warehouse", location.getWarehouse());
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/warehouses", "Склады"),
                Breadcrumb.of("/warehouses/" + location.getWarehouse().getId(), location.getWarehouse().getName()),
                Breadcrumb.current(logicalType(location) + " " + location.getCode())));
        modelMap.addAttribute("stocks", stocks);
        modelMap.addAttribute("totalQty", stocks.stream().mapToInt(Stock::getQty).sum());
        modelMap.addAttribute("modelCount", stocks.stream()
                .map(s -> s.getVariant().getFrameModel().getId())
                .distinct().count());
        modelMap.addAttribute("lastMovements", lastMovements);
        return "locations/show";
    }

    @org.springframework.web.bind.annotation.PostMapping("/{id}/archive")
    public String archive(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            Location location = locationRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Ячейка не найдена"));
            StockService.OperationWithWarning archived = stockService.archiveCell(location);
            redirect.addFlashAttribute("success", "Ячейка перенесена в архив");
            if (archived.warning() != null) redirect.addFlashAttribute("warning", archived.warning());
            return "redirect:/warehouses/" + location.getWarehouse().getId();
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error", e.getMessage() == null ? "Не удалось архивировать ячейку" : e.getMessage());
            return "redirect:/locations/" + id;
        }
    }

    private String logicalType(Location l) {
        if ("SUITCASE".equals(l.getType())) return "Чемодан";
        if ("SHOWCASE".equals(l.getType())) return "Витрина";
        return "Ячейка";
    }
}
