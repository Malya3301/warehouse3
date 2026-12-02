package com.example.warehouse.web;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.FrameModel;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.ColorFinishRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import com.example.warehouse.catalog.repository.GenderRepository;
import com.example.warehouse.catalog.repository.MaterialRepository;
import com.example.warehouse.catalog.repository.ShapeRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
import com.example.warehouse.service.VariantService;
import com.example.warehouse.web.dto.QuickVariantDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * JSON-API окна «+ Новый вариант» (страница справочников и раздел «Модели»).
 *
 * Вся логика создания варианта живёт в единственном сервисе VariantService — том же,
 * что использует приёмка. Здесь только приём параметров, разбор списка размеров
 * и превращение ошибок в понятный JSON, чтобы окно не закрывалось и не теряло данные.
 *
 * Права: /dictionaries/** — ADMIN, MANAGER (см. SecurityConfig). Кладовщику окно
 * не нужно, у него есть приёмка. Представитель доступа к справочникам не имеет.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class CatalogApiController {

    private final VariantService variantService;
    private final BrandRepository brandRepository;
    private final FrameModelRepository frameModelRepository;
    private final ColorRepository colorRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final GenderRepository genderRepository;
    private final MaterialRepository materialRepository;
    private final ShapeRepository shapeRepository;
    private final VariantRepository variantRepository;

    /**
     * Всё, что нужно окну «+ Новый вариант», одним запросом: бренды, цвета и
     * необязательные характеристики новой модели. Окно подгружает это при открытии,
     * поэтому страница-хозяин не обязана ничего дополнительно передавать.
     */
    @GetMapping("/dictionaries/api/refs")
    public Map<String, Object> refs() {
        // Пар больше десяти, поэтому LinkedHashMap, а не Map.of (у него лимит 10).
        Map<String, Object> refs = new java.util.LinkedHashMap<>();
        refs.put("brands", brands());
        refs.put("colors", colors());
        // Типы отделки для окна правки варианта: только активные, в порядке сортировки.
        refs.put("finishes", colorFinishRepository.findByActiveTrueOrderBySortOrderAscNameAsc().stream()
                .map(f -> Map.<String, Object>of("id", f.getId(), "name", f.getName(), "default", f.isDefaultFinish()))
                .toList());
        refs.put("genders", genderRepository.findByArchivedFalseOrderByName().stream()
                .map(g -> Map.<String, Object>of("id", g.getId(), "name", g.getName())).toList());
        refs.put("materials", materialRepository.findByArchivedFalseOrderByName().stream()
                .map(m -> Map.<String, Object>of("id", m.getId(), "name", m.getName())).toList());
        refs.put("shapes", shapeRepository.findByArchivedFalseOrderByName().stream()
                .map(s -> Map.<String, Object>of("id", s.getId(), "name", s.getName())).toList());
        refs.put("minLens", VariantService.MIN_LENS);
        refs.put("maxLens", VariantService.MAX_LENS);
        refs.put("minBridge", VariantService.MIN_BRIDGE);
        refs.put("maxBridge", VariantService.MAX_BRIDGE);
        refs.put("minTemple", VariantService.MIN_TEMPLE);
        refs.put("maxTemple", VariantService.MAX_TEMPLE);
        return refs;
    }

    /** Модели бренда: список модели зависит от выбранного бренда. */
    @GetMapping("/dictionaries/api/models")
    public List<Map<String, Object>> modelsByBrand(@RequestParam Long brandId,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "0") String archived) {
        boolean showArchived = "1".equals(archived) || "true".equalsIgnoreCase(archived);
        return frameModelRepository.findByBrand_IdOrderByCode(brandId).stream()
                .filter(m -> m.isArchived() == showArchived)
                .filter(m -> q == null || q.isBlank() || m.getCode().toLowerCase().contains(q.trim().toLowerCase()))
                .map(this::modelRow)
                .toList();
    }

    /**
     * Модель в окне раздела «Модели»: код, бренд и признаки «есть варианты»,
     * чтобы страница могла предложить понятные действия без лишних запросов.
     */
    private Map<String, Object> modelRow(FrameModel model) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", model.getId());
        row.put("code", model.getCode());
        row.put("brandId", model.getBrand().getId());
        row.put("brandName", model.getBrand().getName());
        row.put("archived", model.isArchived());
        row.put("genderId", model.getGender() != null ? model.getGender().getId() : null);
        row.put("materialId", model.getMaterial() != null ? model.getMaterial().getId() : null);
        row.put("shapeId", model.getShape() != null ? model.getShape().getId() : null);
        row.put("gender", model.getGender() != null ? model.getGender().getName() : null);
        row.put("material", model.getMaterial() != null ? model.getMaterial().getName() : null);
        row.put("shape", model.getShape() != null ? model.getShape().getName() : null);
        row.put("cost", model.getCost());
        row.put("variantsCount", variantRepository.countByFrameModel_IdAndArchivedFalse(model.getId()));

        // <--- ДОБАВИТЬ ЭТУ СТРОКУ:
        row.put("sunglasses", model.isSunglasses());

        return row;
    }

    /** Добавление или изменение модели бренда (окно в разделе «Модели»). */
    /** Добавление или изменение модели бренда (окно в разделе «Модели»). */
    @PostMapping("/dictionaries/api/models")
    public ResponseEntity<?> saveModel(@RequestParam Long brandId,
                                       @RequestParam(required = false) Long modelId,
                                       @RequestParam String code,
                                       @RequestParam(required = false) Long genderId,
                                       @RequestParam(required = false) Long materialId,
                                       @RequestParam(required = false) Long shapeId,
                                       @RequestParam(required = false) Boolean sunglasses,
                                       @RequestParam(required = false) BigDecimal cost) {
        try {
            // <--- 2. ПЕРЕДАТЬ ЕГО В СЕРВИС (7 аргументов)
            FrameModel model = variantService.saveModel(
                    brandId, modelId, code, genderId, materialId, shapeId, sunglasses, cost);
            return ResponseEntity.ok(Map.of("ok", true, "message", "Модель сохранена", "model", modelRow(model)));
        } catch (IllegalArgumentException e) {
            log.warn("Модель не сохранена: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    /**
     * Архивация модели. Правило AGENTS.md: нельзя архивировать то, что используется —
     * модель с активными вариантами архивировать нельзя, сначала разберитесь с вариантами.
     */
    @PostMapping("/dictionaries/api/models/{id}/archive")
    public ResponseEntity<?> archiveModel(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(Map.of("ok", true, "model",
                    modelRow(variantService.archiveModel(id))));
        } catch (IllegalArgumentException e) {
            log.warn("Модель не архивирована: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    /** Возврат модели из архива. */
    @PostMapping("/dictionaries/api/models/{id}/restore")
    public ResponseEntity<?> restoreModel(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(Map.of("ok", true, "model",
                    modelRow(variantService.restoreModel(id))));
        } catch (IllegalArgumentException e) {
            log.warn("Модель не возвращена из архива: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    /** Цвета для окна: активные, «код — название», как в приёмке. */
    @GetMapping("/dictionaries/api/colors")
    public List<Map<String, Object>> colors() {
        return colorRepository.findByArchivedFalseOrderByName().stream()
                .map(c -> Map.<String, Object>of(
                        "id", c.getId(),
                        "code", c.getCode(),
                        "name", c.getName()))
                .toList();
    }

    /** Бренды для окна: если окно открыли не из карточки бренда. */
    @GetMapping("/dictionaries/api/brands")
    public List<Map<String, Object>> brands() {
        return brandRepository.findByArchivedFalseOrderByName().stream()
                .map(b -> Map.<String, Object>of("id", b.getId(), "name", b.getName()))
                .toList();
    }

    /**
     * Создание одного или нескольких вариантов одной модели и цвета.
     *
     * Размеры приходят повторяющимися полями sizeLens/sizeBridge/sizeTemple:
     * сколько троек — столько вариантов. Это самое простое решение без новых
     * форматов и библиотек; окно собирает столько полей, сколько нужно.
     */
    @PostMapping("/dictionaries/api/variants")
    public ResponseEntity<?> createVariants(@RequestParam Long brandId,
                                            @RequestParam(required = false) Long modelId,
                                            @RequestParam(required = false) String newModelCode,
                                            @RequestParam(required = false) Long newModelGenderId,
                                            @RequestParam(required = false) Long newModelMaterialId,
                                            @RequestParam(required = false) Long newModelShapeId,
                                            @RequestParam(required = false) Boolean newModelSunglasses, // <--- 1. ДОБАВИТЬ ПАРАМЕТР
                                            @RequestParam(required = false) Long colorId,
                                            @RequestParam(required = false) String newColorName,
                                            @RequestParam(required = false) String newColorCode,
                                            @RequestParam(required = false) List<Integer> sizeLens,
                                            @RequestParam(required = false) List<Integer> sizeBridge,
                                            @RequestParam(required = false) List<Integer> sizeTemple) {
        try {
            List<int[]> sizes = collectSizes(sizeLens, sizeBridge, sizeTemple);

            FrameModel model = (modelId != null && modelId > 0)
                    ? requireModelOfBrand(modelId, brandId)
                    // <--- 2. ПЕРЕДАТЬ 6 АРГУМЕНТОВ В findOrCreateModel
                    : variantService.findOrCreateModel(brandId, newModelCode,
                    newModelGenderId, newModelMaterialId, newModelShapeId, newModelSunglasses);

            Color color = variantService.findOrCreateColor(colorId, newColorName, newColorCode);

            // ... дальше код без изменений (List<QuickVariantDto> created = new ArrayList<>(); ...)
            List<QuickVariantDto> created = new ArrayList<>();
            for (VariantService.CreateResult result : variantService.findOrCreateAll(model, color, sizes)) {
                created.add(QuickVariantDto.of(result.variant(), result.outcome()));
            }

            boolean allNew = created.stream().allMatch(v -> "CREATED".equals(v.outcome()));
            String message = allNew
                    ? (created.size() == 1 ? "Вариант создан" : "Создано вариантов: " + created.size())
                    : buildDuplicateMessage(created);

            return ResponseEntity.ok(Map.of("ok", true, "message", message, "variants", created));
        } catch (IllegalArgumentException e) {
            log.warn("Вариант не создан: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    /**
     * Понятное сообщение, когда часть размеров уже была: отдельно «уже есть»,
     * отдельно «вернули из архива». Окно покажет ссылки на существующие варианты.
     */
    private String buildDuplicateMessage(List<QuickVariantDto> created) {
        long exists = created.stream().filter(v -> "EXISTS".equals(v.outcome())).count();
        long restored = created.stream().filter(v -> "RESTORED".equals(v.outcome())).count();
        if (exists > 0 && restored == 0) {
            return exists == 1 ? "Такой вариант уже есть — открываем его карточку."
                    : "Часть таких вариантов уже есть (" + exists + " шт.), второй раз не создаём.";
        }
        return "Вариант был в архиве — возвращён из архива (" + restored + " шт.).";
    }

    /** Модель обязана принадлежать выбранному бренду: иначе понятная ошибка, а не чужая модель. */
    private FrameModel requireModelOfBrand(Long modelId, Long brandId) {
        FrameModel model = frameModelRepository.findById(modelId)
                .orElseThrow(() -> new IllegalArgumentException("Модель не найдена"));
        if (brandId != null && !model.getBrand().getId().equals(brandId)) {
            throw new IllegalArgumentException("Выбранная модель относится к другому бренду");
        }
        return model;
    }

    /**
     * Собирает тройки размеров. Число полей должно совпадать: иначе окно прислало
     * неполный набор, и мы честно скажем об этом, а не создадим вариант наугад.
     */
    private List<int[]> collectSizes(List<Integer> lens, List<Integer> bridge, List<Integer> temple) {
        List<Integer> l = lens != null ? lens : List.of();
        List<Integer> b = bridge != null ? bridge : List.of();
        List<Integer> t = temple != null ? temple : List.of();
        if (l.isEmpty() && b.isEmpty() && t.isEmpty()) {
            return List.of(new int[]{0, 0, 0}); // мульти-размер, как в приёмке
        }
        if (l.size() != b.size() || l.size() != t.size()) {
            throw new IllegalArgumentException(
                    "Размер заполнен не полностью: укажите ширину линзы, мост и дужку для каждого размера");
        }
        List<int[]> sizes = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            sizes.add(new int[]{nz(l.get(i)), nz(b.get(i)), nz(t.get(i))});
        }
        return sizes;
    }

    /** Пустое поле размера = 0 («не указано») — то же поведение, что у приёмки. */
    private int nz(Integer value) {
        return value == null ? 0 : value;
    }
}
