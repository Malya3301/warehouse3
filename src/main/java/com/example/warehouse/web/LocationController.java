package com.example.warehouse.web;

import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Movement;
import com.example.warehouse.catalog.Stock;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.MovementRepository;
import com.example.warehouse.catalog.repository.StockRepository;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Страница ячейки: что и сколько в ней лежит (шаг 4 — строки обзора склада кликабельны).
 */
@Controller
@RequestMapping("/locations")
@RequiredArgsConstructor
@Slf4j
public class LocationController {

    private final LocationRepository locationRepository;
    private final StockRepository stockRepository;
    private final MovementRepository movementRepository;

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

    private String logicalType(Location l) {
        if ("SUITCASE".equals(l.getType())) return "Чемодан";
        if ("SHOWCASE".equals(l.getType())) return "Витрина";
        return "Ячейка";
    }
}
