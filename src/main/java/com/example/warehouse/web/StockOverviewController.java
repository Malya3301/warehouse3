package com.example.warehouse.web;

import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.OperationRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.WarehouseRepository;
import com.example.warehouse.service.StockOverviewService;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.ModelStockRow;
import com.example.warehouse.web.dto.PageResult;
import com.example.warehouse.web.dto.StockRow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Обзор склада (шаг 4): одна страница со всеми ячейками, фильтрами, поиском,
 * итогами, двумя видами и вкладками «Склад / Чемоданы / Витрина».
 */
@Controller
@RequestMapping("/stock")
@RequiredArgsConstructor
@Slf4j
public class StockOverviewController {

    private final StockOverviewService overviewService;
    private final WarehouseRepository warehouseRepository;
    private final BrandRepository brandRepository;
    private final ColorRepository colorRepository;
    private final FrameModelRepository frameModelRepository;
    private final LocationRepository locationRepository;
    private final OperationRepository operationRepository;

    @GetMapping("/overview")
    public String overview(@RequestParam(required = false) Long warehouseId,
                           @RequestParam(required = false) String rackCode,
                           @RequestParam(required = false) Long brandId,
                           @RequestParam(required = false) Long modelId,
                           @RequestParam(required = false) Long colorId,
                           @RequestParam(required = false) String q,
                           @RequestParam(required = false) Boolean accessoryOnly,  // <--- НОВОЕ
                           @RequestParam(defaultValue = "stock") String tab,
                           @RequestParam(defaultValue = "cells") String view,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "50") int size,
                           ModelMap modelMap) {

        String activeTab = StockOverviewService.normalizeTab(tab);
        String activeView = "models".equalsIgnoreCase(view) ? "models" : "cells";
        int activePage = StockOverviewService.normalizePage(page);
        int pageSize = StockOverviewService.normalizePageSize(size);

        var filters = new StockOverviewService.Filters(
                warehouseId,
                (rackCode == null || rackCode.isBlank()) ? null : rackCode,
                brandId, modelId, colorId,
                (q == null || q.isBlank()) ? null : q,
                activeTab,
                accessoryOnly  // <--- НОВОЕ: передаём в Filters
        );

        // ... дальше код без изменений ...

        PageResult<StockRow> cells = null;
        PageResult<ModelStockRow> models = null;
        if ("models".equals(activeView)) {
            models = overviewService.byModels(filters, activePage, pageSize);
        } else {
            cells = overviewService.byCells(filters, activePage, pageSize);
        }

        modelMap.addAttribute("recentShipments", operationRepository.findTop5ByTypeOrderByCreatedAtDescIdDesc("SHIPMENT"));
        modelMap.addAttribute("activeTab", activeTab);
        modelMap.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"), Breadcrumb.current("Обзор склада")));
        modelMap.addAttribute("activeView", activeView);
        modelMap.addAttribute("filters", filters);
        modelMap.addAttribute("racks", rackList(warehouseId));
        modelMap.addAttribute("pageMeta", cells != null ? cells : models);
        modelMap.addAttribute("totals", overviewService.totals(filters));

        // Итоги по вкладкам (для подписи «сколько всего»), одним запросом на все три вкладки
        var tabTotals = overviewService.tabTotals();
        modelMap.addAttribute("stockTotalQty", tabTotals.stock());
        modelMap.addAttribute("suitcasesTotalQty", tabTotals.suitcases());
        modelMap.addAttribute("showcaseTotalQty", tabTotals.showcase());

        // Справочники для фильтров
        modelMap.addAttribute("warehouses", warehouseRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("brands", brandRepository.findByArchivedFalseOrderByName());
        modelMap.addAttribute("colors", colorRepository.findByArchivedFalseOrderByName());

        List<FrameModel> brandModels = brandId == null
                ? Collections.emptyList()
                : frameModelRepository.findByBrand_IdAndArchivedFalseOrderByCodeDesc(brandId);
        modelMap.addAttribute("brandModels", brandModels);

        if ("models".equals(activeView)) {
            modelMap.addAttribute("modelRows", models.content());
        } else {
            modelMap.addAttribute("cellRows", cells.content());
        }

        return "stock/overview";
    }

    /** Стеллажи выбранного склада — для фильтра. */
    private List<String> rackList(Long warehouseId) {
        if (warehouseId == null) {
            return new ArrayList<>();
        }
        List<String> racks = new ArrayList<>();
        for (Location l : locationRepository.findByWarehouseIdAndArchivedFalseOrderByCode(warehouseId)) {
            if (l.getRackCode() != null && !racks.contains(l.getRackCode())) {
                racks.add(l.getRackCode());
            }
        }
        Collections.sort(racks);
        return racks;
    }
}
