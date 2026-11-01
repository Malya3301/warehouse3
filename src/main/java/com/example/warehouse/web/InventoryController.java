package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.InventoryService;
import com.example.warehouse.service.InventoryService.CountResult;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

@Controller
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService inventoryService;
    private final LocationRepository locationRepository;
    private final WarehouseRepository warehouseRepository;

    @GetMapping
    public String list(ModelMap model) {
        model.addAttribute("inventories", inventoryService.list());
        model.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"), Breadcrumb.current("Инвентаризация")));
        return "inventory/list";
    }

    @GetMapping("/new")
    public String createPage(ModelMap model) {
        model.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        model.addAttribute("cellOptions", locationRepository.findAll().stream().filter(l -> !l.isArchived() && "SHELF".equals(l.getType()))
                .map(l -> Map.of("id", l.getId(), "code", l.getCode(), "warehouseId", l.getWarehouse().getId(),
                        "rack", l.getRackCode() == null ? "" : l.getRackCode(), "shelf", l.getShelfNumber() == null ? 0 : l.getShelfNumber())).toList());
        model.addAttribute("breadcrumbs", crumbs("Новая инвентаризация"));
        return "inventory/new";
    }

    @GetMapping("/preview")
    @ResponseBody
    public Map<String, Object> preview(@RequestParam String areaType, @RequestParam Long areaId,
                                      @RequestParam(required = false) String rackCode,
                                      @RequestParam(required = false) Integer shelfNumber) {
        var preview = inventoryService.preview(areaType, areaId, rackCode, shelfNumber);
        return Map.of("cells", preview.cells(), "variants", preview.variants());
    }

    @PostMapping
    public String create(@RequestParam String areaType, @RequestParam Long areaId,
                         @RequestParam(required = false) String rackCode,
                         @RequestParam(required = false) Integer shelfNumber,
                         @RequestParam(defaultValue = "true") boolean blind,
                         @RequestParam(required = false) String comment,
                         Authentication auth, RedirectAttributes redirect) {
        try {
            Inventory inv = inventoryService.create(areaType, areaId, rackCode, shelfNumber, blind, comment, auth.getName());
            redirect.addFlashAttribute("success", "Создан черновик инвентаризации №" + inv.getNumber());
            return "redirect:/inventory/" + inv.getId();
        } catch (RuntimeException e) { redirect.addFlashAttribute("error", friendly(e)); return "redirect:/inventory/new"; }
    }

    @GetMapping("/{id}")
    public String details(@PathVariable Long id, ModelMap model) {
        Inventory inv = inventoryService.get(id);
        model.addAttribute("inventory", inv); model.addAttribute("cells", inventoryService.cells(id));
        model.addAttribute("lines", inventoryService.lines(id)); model.addAttribute("scans", inventoryService.scans(id));
        model.addAttribute("reasons", inventoryService.reasons()); model.addAttribute("pending", inventoryService.pending(id));
        model.addAttribute("hasCellsRequiringRecount", inventoryService.hasCellsRequiringRecount(id));
        model.addAttribute("excludedLocationIds", inventoryService.excludedLocationIds(id));
        model.addAttribute("warehouses", warehouseRepository.findAllByOrderByName());
        model.addAttribute("breadcrumbs", crumbs("Инвентаризация №" + inv.getNumber()));
        return InventoryService.REVIEW.equals(inv.getStatus()) || InventoryService.POSTED.equals(inv.getStatus())
                ? "inventory/review" : "inventory/count";
    }

    @PostMapping("/{id}/start")
    public String start(@PathVariable Long id, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.start(id, auth.getName()));
    }

    @PostMapping("/{id}/finish")
    public String finish(@PathVariable Long id, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.finishCounting(id));
    }

    @PostMapping("/{id}/scan")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> scan(@PathVariable Long id, @RequestParam Long locationId,
                                                      @RequestParam String code, Authentication auth) {
        try {
            CountResult result = inventoryService.scan(id, locationId, code, auth.getName());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", !"UNKNOWN".equals(result.type())); body.put("type", result.type());
            body.put("message", result.message()); body.put("quantity", result.quantity());
            body.put("expectedQty", inventoryService.get(id).isBlind() ? null : result.expectedQty());
            if (result.variant() != null) {
                body.put("variantId", result.variant().getId()); body.put("variant", result.variant().getFrameModel().getBrand().getName() + " "
                        + result.variant().getFrameModel().getCode() + " · " + result.variant().getColorsLabel());
            }
            return ResponseEntity.ok(body);
        } catch (RuntimeException e) { return ResponseEntity.badRequest().body(Map.of("ok", false, "message", friendly(e))); }
    }

    @GetMapping("/{id}/cell/{locationId}/lines")
    @ResponseBody
    public List<Map<String, Object>> cellLines(@PathVariable Long id, @PathVariable Long locationId) {
        boolean blind = inventoryService.get(id).isBlind();
        return inventoryService.lines(id).stream().filter(line -> line.getLocation().getId().equals(locationId))
                .map(line -> Map.<String, Object>of("variantId", line.getVariant().getId(), "variant",
                        line.getVariant().getFrameModel().getBrand().getName() + " " + line.getVariant().getFrameModel().getCode()
                                + " · " + line.getVariant().getColorsLabel(), "quantity", line.getCountedQty())).toList();
    }

    @PostMapping("/{id}/manual")
    public String manual(@PathVariable Long id, @RequestParam Long locationId, @RequestParam Long variantId,
                         @RequestParam int quantity, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.manual(id, locationId, variantId, quantity, auth.getName()));
    }

    @PostMapping("/{id}/undo")
    public String undo(@PathVariable Long id, @RequestParam Long locationId, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.undoLast(id, locationId, auth.getName()));
    }

    @PostMapping("/{id}/cell/{locationId}/counted")
    public String counted(@PathVariable Long id, @PathVariable Long locationId, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.markCell(id, locationId, true, auth.getName()));
    }

    @PostMapping("/{id}/cell/{locationId}/unmark")
    public String unmark(@PathVariable Long id, @PathVariable Long locationId, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.markCell(id, locationId, false, auth.getName()));
    }

    @PostMapping("/{id}/cell/{locationId}/exclude")
    public String exclude(@PathVariable Long id, @PathVariable Long locationId, @RequestParam String comment,
                          Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.excludeCell(id, locationId, comment, auth.getName()));
    }

    @PostMapping("/{id}/line/{lineId}/reason")
    public String reason(@PathVariable Long id, @PathVariable Long lineId, @RequestParam Long reasonId,
                         @RequestParam(required = false) String comment, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.setLineReason(id, lineId, reasonId, comment, auth.getName()));
    }

    @PostMapping("/{id}/return-to-counting")
    public String returnToCounting(@PathVariable Long id, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.returnToCounting(id, auth.getName()));
    }

    @PostMapping("/{id}/post")
    public String post(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirmMovements,
                       Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.post(id, auth.getName(), confirmMovements));
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, Authentication auth, RedirectAttributes redirect) {
        return action(id, redirect, () -> inventoryService.cancel(id, auth.getName()));
    }

    private String action(Long id, RedirectAttributes redirect, Runnable action) {
        try { action.run(); redirect.addFlashAttribute("success", "Изменения сохранены"); }
        catch (RuntimeException e) { redirect.addFlashAttribute("error", friendly(e)); }
        return "redirect:/inventory/" + id;
    }

    private String friendly(RuntimeException e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? "Не удалось выполнить действие. Данные не изменены." : e.getMessage();
    }

    private List<Breadcrumb> crumbs(String current) {
        return List.of(Breadcrumb.of("/", "Главная"), Breadcrumb.of("/inventory", "Инвентаризация"), Breadcrumb.current(current));
    }
}
