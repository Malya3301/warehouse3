package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.DeleteMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * JSON-API простых справочников (бренды, цвета, материалы, формы, пол).
 *
 * Нужен, чтобы разделы справочника работали в окне без перезагрузки страницы:
 * добавление, изменение, архивация и возврат из архива. Логика здесь тонкая —
 * это обычные плоские справочники, поэтому переиспользуются существующие репозитории
 * (отдельный сервис не нужен). Магазины — отдельно: у них StoreService (больше правил).
 *
 * Права: /dictionaries/** — ADMIN и MANAGER.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class DictionaryApiController {
    private final AccessoryTypeRepository accessoryTypeRepository;
    private final AccessoryMaterialRepository accessoryMaterialRepository;
    private final BrandRepository brandRepository;
    private final ColorRepository colorRepository;
    private final OperationRepository operationRepository;
    private final StoreRepository storeRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final MaterialRepository materialRepository;
    private final ShapeRepository shapeRepository;
    private final GenderRepository genderRepository;
    private final VariantColorRepository variantColorRepository;
    private final FrameModelRepository frameModelRepository;
    private final VariantRepository variantRepository;

    /** Типы, которые умеет этот контроллер. */
    /** Типы, которые умеет этот контроллер. */
    private static final List<String> TYPES = List.of(
            "brands", "colors", "materials", "shapes", "genders",
            "accessory-types", "accessory-materials"
    );
    /** Список записей: активные или архив, с поиском по названию/коду. */
    @GetMapping("/dictionaries/api/refs/{type}")
    public ResponseEntity<?> list(@PathVariable String type,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "0") String archived) {
        if (!TYPES.contains(type)) {
            return badRequest("Неизвестный справочник");
        }
        boolean showArchived = "1".equals(archived) || "true".equalsIgnoreCase(archived);
        String needle = q == null ? "" : q.trim().toLowerCase();

        List<Map<String, Object>> items = new ArrayList<>();
        for (Object entity : entities(type, showArchived)) {
            Map<String, Object> row = toRow(entity);
            if (!needle.isEmpty()) {
                String haystack = (String.valueOf(row.get("name")) + " " + row.get("code")).toLowerCase();
                if (!haystack.contains(needle)) {
                    continue;
                }
            }
            items.add(row);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("items", items);
        body.put("hasCode", "colors".equals(type));
        return ResponseEntity.ok(body);
    }

    /**
     * Полное удаление записи справочника.
     * Разрешено ТОЛЬКО если запись нигде не используется.
     */
    @DeleteMapping("/dictionaries/api/refs/{type}/{id}")
    public ResponseEntity<?> deleteRef(@PathVariable String type, @PathVariable Long id) {
        if (!TYPES.contains(type)) {
            return badRequest("Неизвестный справочник");
        }

        try {
            switch (type) {
                case "brands" -> {
                    if (frameModelRepository.existsByBrandId(id)) {
                        return badRequest("Нельзя удалить: у этого бренда есть модели.");
                    }
                    brandRepository.deleteById(id);
                }
                case "colors" -> {
                    if (variantColorRepository.existsByColorId(id)) {
                        return badRequest("Нельзя удалить: этот цвет используется в вариантах.");
                    }
                    colorRepository.deleteById(id);
                }
                case "color-finishes" -> {
                    if (variantColorRepository.existsByFinishId(id)) {
                        return badRequest("Нельзя удалить: этот тип цвета используется в вариантах.");
                    }
                    colorFinishRepository.deleteById(id);
                }
                case "materials" -> {
                    if (frameModelRepository.existsByMaterialId(id)) {
                        return badRequest("Нельзя удалить: этот материал используется в моделях.");
                    }
                    materialRepository.deleteById(id);
                }
                case "shapes" -> {
                    if (frameModelRepository.existsByShapeId(id)) {
                        return badRequest("Нельзя удалить: эта форма используется в моделях.");
                    }
                    shapeRepository.deleteById(id);
                }
                case "genders" -> {
                    if (frameModelRepository.existsByGenderId(id)) {
                        return badRequest("Нельзя удалить: этот пол используется в моделях.");
                    }
                    genderRepository.deleteById(id);
                }
                case "accessory-types" -> {
                    if (variantRepository.existsByAccessoryTypeId(id)) {
                        return badRequest("Нельзя удалить: этот тип используется в аксессуарах.");
                    }
                    accessoryTypeRepository.deleteById(id);
                }
                case "accessory-materials" -> {
                    if (variantRepository.existsByAccessoryMaterialId(id)) {
                        return badRequest("Нельзя удалить: этот материал используется в аксессуарах.");
                    }
                    accessoryMaterialRepository.deleteById(id);
                }
                case "stores" -> {
                    if (operationRepository.existsByStoreId(id)) {
                        return badRequest("Нельзя удалить: этот магазин указан в историях операций.");
                    }
                    // Предполагается, что у тебя есть StoreRepository, добавь его в конструктор, если нет
                    // storeRepository.deleteById(id);
                    return badRequest("Удаление магазинов пока не реализовано в API (добавьте StoreRepository).");
                }
                default -> {
                    return badRequest("Удаление для этого типа справочника не настроено.");
                }
            }
            return ResponseEntity.ok(Map.of("ok", true, "message", "Запись полностью удалена"));
        } catch (Exception e) {
            log.error("Ошибка при удалении справочника {}: {}", type, e.getMessage());
            return ResponseEntity.internalServerError().body(Map.of("ok", false, "message", "Ошибка сервера при удалении"));
        }
    }

    /** Добавление записи. Дубль названия — понятная ошибка, а не 500. */
    @PostMapping("/dictionaries/api/refs/{type}")
    public ResponseEntity<?> create(@PathVariable String type,
                                    @RequestParam String name,
                                    @RequestParam(required = false) String code) {
        if (!TYPES.contains(type)) {
            return badRequest("Неизвестный справочник");
        }
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return badRequest("Укажите название");
        }
        return respond(() -> {
            if (duplicate(type, cleanName, null)) {
                throw new IllegalArgumentException("Запись «" + cleanName + "» уже есть в списке");
            }
            return toRow(save(type, null, cleanName, code));
        });
    }

    /** Изменение записи. */
    @PostMapping("/dictionaries/api/refs/{type}/{id}")
    public ResponseEntity<?> update(@PathVariable String type, @PathVariable Long id,
                                    @RequestParam String name,
                                    @RequestParam(required = false) String code) {
        if (!TYPES.contains(type)) {
            return badRequest("Неизвестный справочник");
        }
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return badRequest("Укажите название");
        }
        return respond(() -> {
            if (duplicate(type, cleanName, id)) {
                throw new IllegalArgumentException("Запись «" + cleanName + "» уже есть в списке");
            }
            return toRow(save(type, id, cleanName, code));
        });
    }

    /** Архивация (физического удаления нет). */
    @PostMapping("/dictionaries/api/refs/{type}/{id}/archive")
    public ResponseEntity<?> archive(@PathVariable String type, @PathVariable Long id) {
        return setArchived(type, id, true);
    }


    /** Возврат из архива. */
    @PostMapping("/dictionaries/api/refs/{type}/{id}/restore")
    public ResponseEntity<?> restore(@PathVariable String type, @PathVariable Long id) {
        return setArchived(type, id, false);
    }

    private ResponseEntity<?> setArchived(String type, Long id, boolean archived) {
        if (!TYPES.contains(type)) {
            return badRequest("Неизвестный справочник");
        }
        return respond(() -> {
            switch (type) {
                case "brands" -> {
                    Brand entity = brandRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(brandRepository.save(entity));
                }
                case "colors" -> {
                    Color entity = colorRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(colorRepository.save(entity));
                }
                case "materials" -> {
                    Material entity = materialRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(materialRepository.save(entity));
                }
                case "accessory-types" -> {
                    AccessoryType entity = accessoryTypeRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(accessoryTypeRepository.save(entity));
                }
                case "accessory-materials" -> {
                    AccessoryMaterial entity = accessoryMaterialRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(accessoryMaterialRepository.save(entity));
                }
                case "shapes" -> {
                    Shape entity = shapeRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(shapeRepository.save(entity));
                }
                default -> {
                    Gender entity = genderRepository.findById(id)
                            .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                    entity.setArchived(archived);
                    return toRow(genderRepository.save(entity));
                }
            }
        });
    }

    /** Создаёт или изменяет запись выбранного справочника. */
    private Object save(String type, Long id, String name, String code) {
        String cleanCode = code == null || code.isBlank() ? name : code.trim().toUpperCase();
        switch (type) {
            case "brands" -> {
                Brand entity = id == null ? new Brand() : brandRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return brandRepository.save(entity);
            }
            case "colors" -> {
                Color entity = id == null ? new Color() : colorRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                entity.setCode(cleanCode);
                return colorRepository.save(entity);
            }
            case "materials" -> {
                Material entity = id == null ? new Material() : materialRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return materialRepository.save(entity);
            }
            case "accessory-types" -> {
                AccessoryType entity = id == null ? new AccessoryType() : accessoryTypeRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return accessoryTypeRepository.save(entity);
            }
            case "accessory-materials" -> {
                AccessoryMaterial entity = id == null ? new AccessoryMaterial() : accessoryMaterialRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return accessoryMaterialRepository.save(entity);
            }
            case "shapes" -> {
                Shape entity = id == null ? new Shape() : shapeRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return shapeRepository.save(entity);
            }
            default -> {
                Gender entity = id == null ? new Gender() : genderRepository.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Запись не найдена"));
                entity.setName(name);
                return genderRepository.save(entity);
            }
        }
    }

    /** Записи справочника: активные или архив. */
    private List<?> entities(String type, boolean archived) {
        List<?> all = switch (type) {
            case "brands" -> brandRepository.findAll();
            case "colors" -> colorRepository.findAll();
            case "materials" -> materialRepository.findAll();
            case "shapes" -> shapeRepository.findAll();
            case "accessory-types" -> accessoryTypeRepository.findAll();
            case "accessory-materials" -> accessoryMaterialRepository.findAll();
            default -> genderRepository.findAll();
        };
        List<Object> filtered = new ArrayList<>();
        for (Object entity : all) {
            if (isArchived(entity) == archived) {
                filtered.add(entity);
            }
        }
        filtered.sort((a, b) -> String.valueOf(nameOf(a)).compareToIgnoreCase(String.valueOf(nameOf(b))));
        return filtered;
    }

    /** Проверка дубля названия среди активных записей (без учёта регистра). */
    private boolean duplicate(String type, String name, Long excludeId) {
        for (Object entity : entities(type, false)) {
            if (excludeId != null && excludeId.equals(idOf(entity))) {
                continue;
            }
            if (name.equalsIgnoreCase(String.valueOf(nameOf(entity)))) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> toRow(Object entity) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", idOf(entity));
        row.put("name", nameOf(entity));
        row.put("code", codeOf(entity));
        row.put("archived", isArchived(entity));
        // Для брендов сразу показываем число активных моделей: пользователь видит,
        // есть ли смысл переходить внутрь бренда.
        if (entity instanceof Brand brand) {
            row.put("modelsCount", frameModelRepository.countByBrand_IdAndArchivedFalse(brand.getId()));
        }
        return row;
    }

    private Long idOf(Object entity) {
        if (entity instanceof Brand b) return b.getId();
        if (entity instanceof Color c) return c.getId();
        if (entity instanceof Material m) return m.getId();
        if (entity instanceof Shape s) return s.getId();
        if (entity instanceof AccessoryType t) return t.getId();
        if (entity instanceof AccessoryMaterial am) return am.getId();
        return ((Gender) entity).getId();
    }

    private String nameOf(Object entity) {
        if (entity instanceof Brand b) return b.getName();
        if (entity instanceof Color c) return c.getName();
        if (entity instanceof Material m) return m.getName();
        if (entity instanceof Shape s) return s.getName();
        if (entity instanceof AccessoryType t) return t.getName();
        if (entity instanceof AccessoryMaterial am) return am.getName();
        return ((Gender) entity).getName();
    }

    private boolean isArchived(Object entity) {
        if (entity instanceof Brand b) return b.isArchived();
        if (entity instanceof Color c) return c.isArchived();
        if (entity instanceof Material m) return m.isArchived();
        if (entity instanceof Shape s) return s.isArchived();
        if (entity instanceof AccessoryType t) return t.isArchived();
        if (entity instanceof AccessoryMaterial am) return am.isArchived();
        return ((Gender) entity).isArchived();
    }

    private String codeOf(Object entity) {
        return entity instanceof Color c ? c.getCode() : "";
    }


    private ResponseEntity<?> respond(Supplier<Map<String, Object>> action) {
        try {
            return ResponseEntity.ok(Map.of("ok", true, "item", action.get()));
        } catch (IllegalArgumentException e) {
            log.warn("Справочник не изменён: {}", e.getMessage());
            return badRequest(e.getMessage());
        }
    }

    private ResponseEntity<?> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("ok", false, "message", message));
    }
}
