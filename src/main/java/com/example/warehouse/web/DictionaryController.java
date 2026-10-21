package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap; // <--- ЭТО ГАРАНТИРУЕТ ОТСУТСТВИЕ КОНФЛИКТА ИМЁН!
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/dictionaries")
@RequiredArgsConstructor
@Slf4j
public class DictionaryController {

    private final ColorRepository colorRepository;
    private final MaterialRepository materialRepository;
    private final ShapeRepository shapeRepository;
    private final GenderRepository genderRepository;
    private final BrandRepository brandRepository;
    private final FrameModelRepository frameModelRepository;
    private final VariantRepository variantRepository;
    private final com.example.warehouse.catalog.repository.StockRepository stockRepository;

    @GetMapping
    public String index() {
        return "dictionaries/index";
    }

    /**
     * Справочник магазинов: страница со списком, поиском и окнами.
     * Данные подгружает StoreApiController (JSON), страница ничего не рендерит списком.
     */
    @GetMapping("/stores")
    public String stores(ModelMap modelMap) {
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries", "Справочники"),
                Breadcrumb.current("Магазины")));
        return "dictionaries/stores";
    }

    @GetMapping("/{type}")
    public String show(@PathVariable String type, ModelMap modelMap) {
        switch (type) {
            case "colors" -> {
                modelMap.addAttribute("items", colorRepository.findByArchivedFalseOrderByName());
                modelMap.addAttribute("title", "Цвета");
                modelMap.addAttribute("type", "colors");
                modelMap.addAttribute("hasCode", true);
            }
            case "materials" -> {
                modelMap.addAttribute("items", materialRepository.findByArchivedFalseOrderByName());
                modelMap.addAttribute("title", "Материалы");
                modelMap.addAttribute("type", "materials");
                modelMap.addAttribute("hasCode", false);
            }
            case "shapes" -> {
                modelMap.addAttribute("items", shapeRepository.findByArchivedFalseOrderByName());
                modelMap.addAttribute("title", "Формы");
                modelMap.addAttribute("type", "shapes");
                modelMap.addAttribute("hasCode", false);
            }
            case "genders" -> {
                modelMap.addAttribute("items", genderRepository.findByArchivedFalseOrderByName());
                modelMap.addAttribute("title", "Полы");
                modelMap.addAttribute("type", "genders");
                modelMap.addAttribute("hasCode", false);
            }
            case "brands" -> {
                modelMap.addAttribute("brands", brandRepository.findByArchivedFalseOrderByName());
                modelMap.addAttribute("type", "brands");
                modelMap.addAttribute("hasCode", false);
                modelMap.addAttribute("title", "Бренды");
                modelMap.addAttribute("breadcrumbs", List.of(
                        Breadcrumb.of("/", "Главная"),
                        Breadcrumb.of("/dictionaries", "Справочники"),
                        Breadcrumb.current("Бренды")));
                return "dictionaries/brands";
            }
            default -> { return "redirect:/dictionaries"; }
        }
        return "dictionaries/show";
    }

    @PostMapping("/{type}")
    public String add(@PathVariable String type, @RequestParam String name, @RequestParam(required = false) String code, RedirectAttributes redirectAttributes) {
        switch (type) {
            case "colors" -> {
                Color c = new Color(); c.setName(name); c.setCode((code != null && !code.isBlank()) ? code : name); colorRepository.save(c);
            }
            case "materials" -> { Material m = new Material(); m.setName(name); materialRepository.save(m); }
            case "shapes" -> { Shape s = new Shape(); s.setName(name); shapeRepository.save(s); }
            case "genders" -> { Gender g = new Gender(); g.setName(name); genderRepository.save(g); }
            case "brands" -> { Brand b = new Brand(); b.setName(name); brandRepository.save(b); log.info("Создан новый бренд: {}", b.getName()); }
            default -> { return "redirect:/dictionaries"; }
        }
        redirectAttributes.addFlashAttribute("success", "Добавлено");
        return "redirect:/dictionaries/" + type;
    }

    @PostMapping("/{type}/{id}/archive")
    public String archive(@PathVariable String type, @PathVariable Long id, RedirectAttributes redirectAttributes) {
        switch (type) {
            case "colors" -> colorRepository.findById(id).ifPresent(c -> { c.setArchived(true); colorRepository.save(c); });
            case "materials" -> materialRepository.findById(id).ifPresent(m -> { m.setArchived(true); materialRepository.save(m); });
            case "shapes" -> shapeRepository.findById(id).ifPresent(s -> { s.setArchived(true); shapeRepository.save(s); });
            case "genders" -> genderRepository.findById(id).ifPresent(g -> { g.setArchived(true); genderRepository.save(g); });
            case "brands" -> brandRepository.findById(id).ifPresent(b -> { b.setArchived(true); brandRepository.save(b); });
        }
        redirectAttributes.addFlashAttribute("success", "Архивировано");
        return "redirect:/dictionaries/" + type;
    }

    /**
     * Архивация варианта. Правило AGENTS.md: нельзя архивировать вариант с ненулевым остатком.
     * Физического удаления нет — только флаг «в архиве».
     */
    @PostMapping("/variants/{id}/archive")
    public String archiveVariant(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Variant variant = variantRepository.findById(id).orElse(null);
        if (variant == null) {
            redirectAttributes.addFlashAttribute("error", "Вариант не найден");
            return "redirect:/dictionaries";
        }

        int qty = stockRepository.sumQtyByVariantId(id);
        if (qty > 0) {
            redirectAttributes.addFlashAttribute("error",
                    "Нельзя архивировать: на складе осталось " + qty + " шт. ("
                    + variant.getFrameModel().getCode() + " " + variant.getColor().getName()
                    + "). Сначала оформите списание или перемещение.");
            return "redirect:/dictionaries/models/" + variant.getFrameModel().getId() + "/variants";
        }

        variant.setArchived(true);
        variantRepository.save(variant);
        redirectAttributes.addFlashAttribute("success", "Вариант " + variant.getBarcode() + " перенесён в архив");
        return "redirect:/dictionaries/models/" + variant.getFrameModel().getId() + "/variants";
    }

    // === МОДЕЛИ ===
    @GetMapping("/brands/{brandId}/models")
    public String showModels(@PathVariable Long brandId, ModelMap modelMap) {
        log.info(">>> ЗАХОДИМ В showModels, brandId = {}", brandId);

        Brand brand = brandRepository.findById(brandId).orElseThrow();
        modelMap.addAttribute("brand", brand);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries", "Справочники"),
                Breadcrumb.of("/dictionaries/brands", "Бренды"),
                Breadcrumb.current(brand.getName())));

        // 1. Модели
        List<FrameModel> models = frameModelRepository.findByBrand_IdAndArchivedFalseOrderByCodeDesc(brandId);
        modelMap.addAttribute("modelsList", models != null ? models : new java.util.ArrayList<>());

        // 2. Справочники для выпадающих списков (с защитой от null)
        List<Gender> genders = genderRepository.findByArchivedFalseOrderByName();
        modelMap.addAttribute("genders", genders != null ? genders : new java.util.ArrayList<>());

        List<Material> materials = materialRepository.findByArchivedFalseOrderByName();
        modelMap.addAttribute("materials", materials != null ? materials : new java.util.ArrayList<>());

        List<Shape> shapes = shapeRepository.findByArchivedFalseOrderByName();
        modelMap.addAttribute("shapes", shapes != null ? shapes : new java.util.ArrayList<>());

        return "dictionaries/models";
    }

    @PostMapping("/brands/{brandId}/models")
    public String addModel(@PathVariable Long brandId, @RequestParam String code,
                           @RequestParam(required = false) Long genderId, @RequestParam(required = false) Long materialId,
                           @RequestParam(required = false) Long shapeId, RedirectAttributes redirectAttributes) {

        Brand brand = brandRepository.findById(brandId).orElseThrow();
        String normalizedCode = code.trim().toUpperCase();
        if (frameModelRepository.findByBrandIdAndCode(brandId, normalizedCode).isPresent()) {
            redirectAttributes.addFlashAttribute("error", "Модель с кодом " + normalizedCode + " уже есть у бренда " + brand.getName());
            return "redirect:/dictionaries/brands/" + brandId + "/models";
        }

        FrameModel m = new FrameModel();
        m.setBrand(brand); m.setCode(normalizedCode);
        if (genderId != null) m.setGender(genderRepository.findById(genderId).orElse(null));
        if (materialId != null) m.setMaterial(materialRepository.findById(materialId).orElse(null));
        if (shapeId != null) m.setShape(shapeRepository.findById(shapeId).orElse(null));

        frameModelRepository.save(m);
        log.info("Создана новая модель: {} для бренда {}", m.getCode(), brand.getName());
        redirectAttributes.addFlashAttribute("success", "Модель " + code + " создана");
        return "redirect:/dictionaries/brands/" + brandId + "/models";
    }

    // === ВАРИАНТЫ ===
    @GetMapping("/models/{modelId}/variants")
    public String showVariants(@PathVariable Long modelId, ModelMap modelMap) {
        FrameModel fm = frameModelRepository.findById(modelId).orElseThrow();
        modelMap.addAttribute("frameModel", fm);
        modelMap.addAttribute("variants", variantRepository.findByFrameModel_IdAndArchivedFalse(modelId));
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries", "Справочники"),
                Breadcrumb.of("/dictionaries/brands", "Бренды"),
                Breadcrumb.of("/dictionaries/brands/" + fm.getBrand().getId() + "/models", fm.getBrand().getName()),
                Breadcrumb.current("Модель " + fm.getCode())));
        modelMap.addAttribute("colors", colorRepository.findByArchivedFalseOrderByName());
        return "dictionaries/variants";
    }

    @PostMapping("/models/{modelId}/variants")
    public String addVariant(@PathVariable Long modelId, @RequestParam Long colorId,
                             @RequestParam int sizeLens, @RequestParam int sizeBridge, @RequestParam int sizeTemple,
                             RedirectAttributes redirectAttributes) {

        FrameModel fm = frameModelRepository.findById(modelId).orElseThrow();
        Color color = colorRepository.findById(colorId).orElseThrow();

        Variant v = new Variant();
        v.setFrameModel(fm); v.setColor(color);
        v.setSizeLens(sizeLens); v.setSizeBridge(sizeBridge); v.setSizeTemple(sizeTemple);
        v.setBarcode(String.valueOf(variantRepository.getNextVariantBarcodeSeq()));

        variantRepository.save(v);
        log.info("Создан новый вариант: штрихкод {} для модели {}", v.getBarcode(), fm.getCode());
        redirectAttributes.addFlashAttribute("success", "Вариант создан со штрихкодом: " + v.getBarcode());
        return "redirect:/dictionaries/models/" + modelId + "/variants";
    }
}
