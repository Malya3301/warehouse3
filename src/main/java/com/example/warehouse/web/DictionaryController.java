package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.service.VariantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap; // <--- ЭТО ГАРАНТИРУЕТ ОТСУТСТВИЕ КОНФЛИКТА ИМЁН!
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/dictionaries")
@RequiredArgsConstructor
@Slf4j
public class DictionaryController {
    private final AccessoryTypeRepository accessoryTypeRepository;
    private final AccessoryMaterialRepository accessoryMaterialRepository;
    private final ColorRepository colorRepository;
    private final MaterialRepository materialRepository;
    private final ShapeRepository shapeRepository;
    private final GenderRepository genderRepository;
    private final BrandRepository brandRepository;
    private final FrameModelRepository frameModelRepository;
    private final VariantRepository variantRepository;
    private final com.example.warehouse.catalog.repository.StockRepository stockRepository;
    private final com.example.warehouse.catalog.repository.MovementRepository movementRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final VariantColorRepository variantColorRepository;
    private final VariantService variantService;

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
                modelMap.addAttribute("items", colorRepository.findAllByColorOrder());
                modelMap.addAttribute("title", "Цвета");
                modelMap.addAttribute("type", "colors");
                modelMap.addAttribute("hasCode", true);
                modelMap.addAttribute("finishes", colorFinishRepository.findAll());
                modelMap.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"),
                        Breadcrumb.of("/dictionaries", "Справочники"), Breadcrumb.current("Цвета")));
                return "dictionaries/colors";
            }
            case "color-finishes" -> {
                modelMap.addAttribute("items", colorFinishRepository.findAll().stream()
                        .sorted(java.util.Comparator.comparingInt(ColorFinish::getSortOrder)
                                .thenComparing(ColorFinish::getName, String.CASE_INSENSITIVE_ORDER)).toList());
                modelMap.addAttribute("title", "Типы цветов");
                modelMap.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"),
                        Breadcrumb.of("/dictionaries", "Справочники"), Breadcrumb.current("Типы цветов")));
                return "dictionaries/color-finishes";
            }
            case "accessory-types" -> {
                modelMap.addAttribute("title", "Типы аксессуаров");
                modelMap.addAttribute("icon", "🎁");
                modelMap.addAttribute("type", "accessory-types");
                modelMap.addAttribute("hasCode", false);
            }
            case "accessory-materials" -> {
                modelMap.addAttribute("title", "Материалы аксессуаров");
                modelMap.addAttribute("icon", "🧵");
                modelMap.addAttribute("type", "accessory-materials");
                modelMap.addAttribute("hasCode", false);
            }
            case "materials" -> {
                modelMap.addAttribute("title", "Материалы");
                modelMap.addAttribute("icon", "🔩");
                modelMap.addAttribute("type", "materials");
                modelMap.addAttribute("hasCode", false);
            }
            case "shapes" -> {
                modelMap.addAttribute("title", "Формы");
                modelMap.addAttribute("icon", "🔷");
                modelMap.addAttribute("type", "shapes");
                modelMap.addAttribute("hasCode", false);
            }
            case "genders" -> {
                modelMap.addAttribute("title", "Пол");
                modelMap.addAttribute("icon", "👤");
                modelMap.addAttribute("type", "genders");
                modelMap.addAttribute("hasCode", false);
            }
            case "brands" -> {
                modelMap.addAttribute("type", "brands");
                modelMap.addAttribute("hasCode", false);
                modelMap.addAttribute("title", "Бренды");
                modelMap.addAttribute("icon", "🏷️");
            }
            default -> { return "redirect:/dictionaries"; }
        }
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries", "Справочники"),
                Breadcrumb.current((String) modelMap.get("title"))));
        return "dictionaries/simple";
    }

    @PostMapping("/colors/save")
    public String saveColor(@RequestParam(required = false) Long id, @RequestParam String name,
                            @RequestParam String code, @RequestParam String hex,
                            @RequestParam ColorGroup colorGroup, @RequestParam(required = false) Integer sortOrder,
                            @RequestParam(required = false) String shortName, RedirectAttributes flash) {
        try {
            if (hex == null || !hex.matches("^#[0-9A-Fa-f]{6}$")) throw new IllegalArgumentException("Укажите цвет в формате #RRGGBB");
            if (name == null || name.isBlank() || code == null || code.isBlank()) throw new IllegalArgumentException("Укажите название и код цвета");
            if (name.trim().length() > 50 || code.trim().length() > 50 || (shortName != null && shortName.length() > 50)) {
                throw new IllegalArgumentException("Название, код и короткая подпись должны быть не длиннее 50 символов");
            }
            colorRepository.findAll().stream().filter(other -> id == null || !other.getId().equals(id))
                    .filter(other -> other.getName().equalsIgnoreCase(name.trim())).findAny()
                    .ifPresent(other -> { throw new IllegalArgumentException("Цвет с таким названием уже существует"); });
            colorRepository.findAll().stream().filter(other -> id == null || !other.getId().equals(id))
                    .filter(other -> other.getCode().equalsIgnoreCase(code.trim())).findAny()
                    .ifPresent(other -> { throw new IllegalArgumentException("Цвет с таким кодом уже существует"); });
            Color color = id == null ? new Color() : colorRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Цвет не найден"));
            color.setName(name.trim()); color.setCode(code.trim()); color.setHex(hex); color.setColorGroup(colorGroup);
            color.setSortOrder(sortOrder); color.setShortName(shortName == null || shortName.isBlank() ? null : shortName.trim());
            colorRepository.save(color);
            flash.addFlashAttribute("success", "Цвет сохранён");
        } catch (RuntimeException e) { flash.addFlashAttribute("error", readableMessage(e, "Не удалось сохранить цвет")); }
        return "redirect:/dictionaries/colors";
    }

    @PostMapping("/colors/{id}/archive")
    public String archiveColor(@PathVariable Long id, @RequestParam(defaultValue = "true") boolean archived,
                               RedirectAttributes flash) {
        Color color = colorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Цвет не найден"));
        color.setArchived(archived);
        colorRepository.save(color);
        flash.addFlashAttribute("success", archived ? "Цвет отключён" : "Цвет включён");
        return "redirect:/dictionaries/colors";
    }

    @PostMapping("/color-finishes/save")
    @org.springframework.transaction.annotation.Transactional
    public String saveFinish(@RequestParam(required = false) Long id, @RequestParam String name,
                             @RequestParam int sortOrder, @RequestParam(defaultValue = "false") boolean defaultFinish,
                             @RequestParam(defaultValue = "false") boolean active, RedirectAttributes flash) {
        try {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Укажите название типа");
            if (name.trim().length() > 50) throw new IllegalArgumentException("Название типа не должно быть длиннее 50 символов");
            ColorFinish finish = id == null ? new ColorFinish() : colorFinishRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Тип цвета не найден"));
            colorFinishRepository.findAll().stream().filter(other -> other.getName().equalsIgnoreCase(name.trim()))
                    .filter(other -> id == null || !other.getId().equals(id)).findAny()
                    .ifPresent(other -> { throw new IllegalArgumentException("Тип с таким названием уже существует"); });
            if (defaultFinish && !active) throw new IllegalArgumentException("Тип по умолчанию должен быть активен");
            if (!defaultFinish && finish.isDefaultFinish()) {
                throw new IllegalArgumentException("Оставьте хотя бы один тип цвета по умолчанию");
            }
            if (defaultFinish) colorFinishRepository.findAll().stream().filter(ColorFinish::isDefaultFinish)
                    .filter(f -> !f.getId().equals(id)).forEach(f -> { f.setDefaultFinish(false); colorFinishRepository.save(f); });
            finish.setName(name.trim()); finish.setSortOrder(sortOrder); finish.setDefaultFinish(defaultFinish);
            if (id == null) finish.setActive(active);
            colorFinishRepository.save(finish);
            if (defaultFinish) flash.addFlashAttribute("success", "Тип цвета сохранён как тип по умолчанию");
            else flash.addFlashAttribute("success", "Тип цвета сохранён");
        } catch (RuntimeException e) { flash.addFlashAttribute("error", readableMessage(e, "Не удалось сохранить тип цвета")); }
        return "redirect:/dictionaries/color-finishes";
    }

    @PostMapping("/color-finishes/{id}/deactivate")
    public String deactivateFinish(@PathVariable Long id, RedirectAttributes flash) {
        ColorFinish finish = colorFinishRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Тип цвета не найден"));
        if (finish.isDefaultFinish()) flash.addFlashAttribute("error", "Сначала назначьте типом по умолчанию другой тип.");
        else { finish.setActive(false); colorFinishRepository.save(finish); flash.addFlashAttribute("success", "Тип цвета отключён"); }
        return "redirect:/dictionaries/color-finishes";
    }

    @PostMapping("/color-finishes/{id}/activate")
    public String activateFinish(@PathVariable Long id, RedirectAttributes flash) {
        ColorFinish finish = colorFinishRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Тип цвета не найден"));
        finish.setActive(true);
        colorFinishRepository.save(finish);
        flash.addFlashAttribute("success", "Тип цвета включён");
        return "redirect:/dictionaries/color-finishes";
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
            case "accessory-types" -> { AccessoryType t = new AccessoryType(); t.setName(name); accessoryTypeRepository.save(t); }
            case "accessory-materials" -> { AccessoryMaterial am = new AccessoryMaterial(); am.setName(name); accessoryMaterialRepository.save(am); }
            case "brands" -> { Brand b = new Brand(); b.setName(name); brandRepository.save(b); log.info("Создан новый бренд: {}", b.getName()); }
            default -> { return "redirect:/dictionaries"; }
        }
        redirectAttributes.addFlashAttribute("success", "Добавлено");
        return "redirect:/dictionaries/" + type;
    }

    @PostMapping("/{type}/{id}/archive")
    public String archive(@PathVariable String type, @PathVariable Long id, RedirectAttributes redirectAttributes) {
        switch (type) {
            case "colors" -> colorRepository.findById(id).ifPresent(c -> {
                if (variantColorRepository.existsByColor_Id(id)) redirectAttributes.addFlashAttribute("error", "Цвет используется вариантом и не может быть отключён");
                else { c.setArchived(true); colorRepository.save(c); }
            });
            case "materials" -> materialRepository.findById(id).ifPresent(m -> { m.setArchived(true); materialRepository.save(m); });
            case "shapes" -> shapeRepository.findById(id).ifPresent(s -> { s.setArchived(true); shapeRepository.save(s); });
            case "accessory-types" -> accessoryTypeRepository.findById(id).ifPresent(t -> { t.setArchived(true); accessoryTypeRepository.save(t); });
            case "accessory-materials" -> accessoryMaterialRepository.findById(id).ifPresent(am -> { am.setArchived(true); accessoryMaterialRepository.save(am); });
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
                    + variant.getFrameModel().getCode() + " " + variant.getColorsLabel()
                    + "). Сначала оформите списание или перемещение.");
            return "redirect:/dictionaries/models/" + variant.getFrameModel().getId() + "/variants";
        }

        variant.setArchived(true);
        variantRepository.save(variant);
        redirectAttributes.addFlashAttribute("success", "Вариант " + variant.getBarcode() + " перенесён в архив");
        return "redirect:/dictionaries/models/" + variant.getFrameModel().getId() + "/variants";
    }

    @PostMapping("/colors/{id}/delete")
    public String deleteColor(@PathVariable Long id, RedirectAttributes flash) {
        try {
            // Проверяем и новую таблицу связей, и устаревшую колонку в variants
            if (variantColorRepository.existsByColorId(id) || variantRepository.existsByColorId(id)) {
                flash.addFlashAttribute("error",
                        "Нельзя удалить: этот цвет привязан к одному или нескольким вариантам. " +
                                "Даже если остаток на складе равен 0 или вариант в архиве, цвет нельзя удалить, " +
                                "чтобы сохранить историю и целостность данных. Сначала измените цвет в карточке варианта.");
            } else {
                colorRepository.deleteById(id);
                flash.addFlashAttribute("success", "Цвет полностью удалён.");
            }
        } catch (Exception e) {
            flash.addFlashAttribute("error", "Не удалось удалить цвет. Обновите страницу и попробуйте ещё раз.");
        }
        return "redirect:/dictionaries/colors";
    }

    @PostMapping("/color-finishes/{id}/delete")
    public String deleteColorFinish(@PathVariable Long id, RedirectAttributes flash) {
        try {
            if (variantColorRepository.existsByFinishId(id)) {
                flash.addFlashAttribute("error",
                        "Нельзя удалить: этот тип цвета используется в вариантах. " +
                                "Чтобы удалить его, сначала измените тип отделки в карточках соответствующих вариантов.");
            } else {
                colorFinishRepository.deleteById(id);
                flash.addFlashAttribute("success", "Тип цвета полностью удалён.");
            }
        } catch (Exception e) {
            flash.addFlashAttribute("error", "Не удалось удалить тип цвета. Обновите страницу и попробуйте ещё раз.");
        }
        return "redirect:/dictionaries/color-finishes";
    }

    // === МОДЕЛИ ===

    private String readableMessage(RuntimeException exception, String fallback) {
        return exception.getMessage() == null || exception.getMessage().isBlank()
                ? fallback
                : exception.getMessage();
    }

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
                           @RequestParam(required = false) Long shapeId,
                           @RequestParam(required = false) Boolean sunglasses, // <--- ДОБАВИТЬ
                           RedirectAttributes redirectAttributes) {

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
        if (sunglasses != null) m.setSunglasses(sunglasses); // <--- ДОБАВИТЬ

        frameModelRepository.save(m);
        log.info("Создана новая модель: {} для бренда {}", m.getCode(), brand.getName());
        redirectAttributes.addFlashAttribute("success", "Модель " + code + " создана");
        return "redirect:/dictionaries/brands/" + brandId + "/models";
    }

    // === ВАРИАНТЫ ===
    @GetMapping("/models/{modelId}/variants")
    public String showVariants(@PathVariable Long modelId,
                               @RequestParam(defaultValue = "all") String filter,
                               ModelMap modelMap) {
        FrameModel fm = frameModelRepository.findById(modelId).orElseThrow();
        List<Variant> all = variantRepository.findByFrameModel_IdAndArchivedFalse(modelId);
        List<Long> ids = all.stream().map(Variant::getId).toList();
        java.util.Set<Long> withMoves = ids.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(movementRepository.findVariantIdsWithMovements(ids));
        java.util.Set<Long> withStock = ids.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(stockRepository.findVariantIdsWithPositiveStock(ids));

        java.util.Set<Long> unusedIds = new java.util.HashSet<>();
        for (Variant v : all) {
            if (!withMoves.contains(v.getId()) && !withStock.contains(v.getId())) {
                unusedIds.add(v.getId());
            }
        }
        List<Variant> displayed = "unused".equalsIgnoreCase(filter)
                ? all.stream().filter(v -> unusedIds.contains(v.getId())).toList()
                : all;

        modelMap.addAttribute("frameModel", fm);
        modelMap.addAttribute("variants", displayed);
        modelMap.addAttribute("totalCount", all.size());
        modelMap.addAttribute("unusedCount", unusedIds.size());
        modelMap.addAttribute("unusedIds", unusedIds);
        modelMap.addAttribute("filter", "unused".equalsIgnoreCase(filter) ? "unused" : "all");
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/dictionaries", "Справочники"),
                Breadcrumb.of("/dictionaries/brands", "Бренды"),
                Breadcrumb.of("/dictionaries/brands/" + fm.getBrand().getId() + "/models", fm.getBrand().getName()),
                Breadcrumb.current("Модель " + fm.getCode())));
        modelMap.addAttribute("colors", colorRepository.findByArchivedFalseOrderByName());
        return "dictionaries/variants";
    }

    @PostMapping("/models/{modelId}/variants/archive-unused")
    public String archiveUnusedVariants(@PathVariable Long modelId, RedirectAttributes redirectAttributes) {
        FrameModel fm = frameModelRepository.findById(modelId).orElseThrow();
        List<Variant> all = variantRepository.findByFrameModel_IdAndArchivedFalse(modelId);
        List<Long> ids = all.stream().map(Variant::getId).toList();
        java.util.Set<Long> withMoves = ids.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(movementRepository.findVariantIdsWithMovements(ids));
        java.util.Set<Long> withStock = ids.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(stockRepository.findVariantIdsWithPositiveStock(ids));

        List<Variant> toArchive = new java.util.ArrayList<>();
        for (Variant v : all) {
            if (!withMoves.contains(v.getId()) && !withStock.contains(v.getId())) {
                v.setArchived(true);
                toArchive.add(v);
            }
        }
        if (!toArchive.isEmpty()) {
            variantRepository.saveAll(toArchive);
            log.info("Архивировано {} вариантов без остатка и движений у модели {}", toArchive.size(), fm.getCode());
            redirectAttributes.addFlashAttribute("success",
                    "Перенесено в архив вариантов без остатка и движений: " + toArchive.size() + " шт.");
        } else {
            redirectAttributes.addFlashAttribute("info", "Нет вариантов для архивации");
        }
        return "redirect:/dictionaries/models/" + modelId + "/variants";
    }

    @PostMapping("/models/{modelId}/variants")
    public String addVariant(@PathVariable Long modelId, @RequestParam Long colorId,
                             @RequestParam int sizeLens, @RequestParam int sizeBridge, @RequestParam int sizeTemple,
                             RedirectAttributes redirectAttributes) {

        FrameModel fm = frameModelRepository.findById(modelId).orElseThrow();
        Color color = colorRepository.findById(colorId).orElseThrow();

        Variant v = variantService.findOrCreate(new VariantService.CreateRequest(
                fm, color, sizeLens, sizeBridge, sizeTemple)).variant();
        log.info("Создан новый вариант: штрихкод {} для модели {}", v.getBarcode(), fm.getCode());
        redirectAttributes.addFlashAttribute("success", "Вариант создан со штрихкодом: " + v.getBarcode());
        return "redirect:/dictionaries/models/" + modelId + "/variants";
    }

    @PostMapping("/dictionaries/api/models")
    @ResponseBody
    public ResponseEntity<?> saveModelApi(@RequestParam Long brandId, @RequestParam String code,
                                          @RequestParam(required = false) Long genderId,
                                          @RequestParam(required = false) Long materialId,
                                          @RequestParam(required = false) Long shapeId,
                                          @RequestParam(required = false) Boolean sunglasses,
                                          @RequestParam(required = false) BigDecimal cost,
                                          @RequestParam(required = false) Long modelId) {
        try {
            FrameModel saved = variantService.saveModel(
                    brandId, modelId, code, genderId, materialId, shapeId, sunglasses, cost);
            return ResponseEntity.ok(Map.of("ok", true, "message", "Модель сохранена"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }
}
