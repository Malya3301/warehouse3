package com.example.warehouse.web;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.service.VariantEditService;
import com.example.warehouse.service.VariantService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** API окна правки одного варианта. Все POST-запросы защищены CSRF. */
@RestController
@RequestMapping("/variants/{id}")
@RequiredArgsConstructor
public class VariantEditApiController {

    private final VariantEditService editService;
    private final VariantRepository variantRepository;
    private final FrameModelRepository frameModelRepository;
    private final ColorRepository colorRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final VariantChangeRepository changeRepository;
    private final AppUserRepository userRepository;
    private final VariantService variantService;

    @GetMapping("/edit-data")
    public ResponseEntity<?> editData(@PathVariable Long id) {
        Variant variant = requireVariant(id);
        FrameModel model = variant.getFrameModel();
        List<Map<String, Object>> colors = new ArrayList<>();
        for (VariantColor vc : variant.getVariantColors()) {
            colors.add(Map.of("colorId", vc.getColor().getId(), "finishId", vc.getFinish().getId()));
        }
        return ResponseEntity.ok(Map.of(
                "ok", true,
                "variant", Map.of(
                        "id", variant.getId(),
                        "barcode", variant.getBarcode(),
                        "brandId", model.getBrand().getId(),
                        "modelId", model.getId(),
                        "sizeLens", variant.getSizeLens(),
                        "sizeBridge", variant.getSizeBridge(),
                        "sizeTemple", variant.getSizeTemple(),
                        "colors", colors),
                "history", historyRows(variant.getId())));
    }

    @GetMapping("/history")
    public ResponseEntity<?> history(@PathVariable Long id) {
        Variant variant = requireVariant(id);
        return ResponseEntity.ok(Map.of("ok", true, "history", historyRows(variant.getId())));
    }

    @PostMapping("/edit-preview")
    public ResponseEntity<?> preview(@PathVariable Long id, @RequestBody EditRequest request, Authentication auth) {
        try {
            Variant variant = requireVariant(id);
            AppUser user = requireUser(auth);
            VariantEditService.UpdateRequest update = buildUpdate(request);
            VariantEditService.Preview preview = editService.preview(variant, update, user);
            List<Map<String, Object>> rows = preview.rows().stream()
                    .map(row -> Map.<String, Object>of("field", row.field(), "oldValue", row.oldValue(), "newValue", row.newValue()))
                    .toList();
            return ResponseEntity.ok(Map.of(
                    "ok", true,
                    "rows", rows,
                    "duplicate", duplicateRow(preview.duplicate()),
                    "cellConflicts", preview.cellConflicts()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return badRequest(e.getMessage());
        }
    }

    @PostMapping("/edit")
    public ResponseEntity<?> edit(@PathVariable Long id, @RequestBody EditRequest request, Authentication auth) {
        try {
            Variant variant = requireVariant(id);
            AppUser user = requireUser(auth);
            VariantEditService.UpdateRequest update = buildUpdate(request);
            VariantEditService.UpdateResult result = editService.apply(variant, update, user, null);
            return ResponseEntity.ok(Map.of(
                    "ok", true,
                    "message", "Изменения сохранены. Штрихкод остался прежним: " + result.variant().getBarcode(),
                    "printUrl", "/variants/" + result.variant().getId() + "/print",
                    "barcode", result.variant().getBarcode()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return badRequest(e.getMessage());
        }
    }

    private AppUser requireUser(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            throw new IllegalArgumentException("Пользователь не найден");
        }
        return userRepository.findByUsername(auth.getName())
                .filter(AppUser::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));
    }

    private VariantEditService.UpdateRequest buildUpdate(EditRequest request) {
        if (request == null) throw new IllegalArgumentException("Заполните данные варианта");
        FrameModel model = resolveModel(request);
        if (request.colors() == null || request.colors().isEmpty()) throw new IllegalArgumentException("Добавьте хотя бы один цвет");
        List<VariantService.ColorChoice> choices = new ArrayList<>();
        int position = 0;
        for (ColorInput input : request.colors()) {
            Color color = colorRepository.findById(input.colorId())
                    .orElseThrow(() -> new IllegalArgumentException("Цвет не найден"));
            ColorFinish finish = colorFinishRepository.findById(input.finishId())
                    .filter(ColorFinish::isActive)
                    .orElseThrow(() -> new IllegalArgumentException("Тип отделки не найден или отключён"));
            choices.add(new VariantService.ColorChoice(color, finish, position++));
        }
        boolean noSize = request.noSize();
        return new VariantEditService.UpdateRequest(model, choices,
                noSize ? 0 : request.sizeLens(), noSize ? 0 : request.sizeBridge(),
                noSize ? 0 : request.sizeTemple(), request.reason());
    }

    private FrameModel resolveModel(EditRequest request) {
        if (request.modelId() != null) {
            if (request.brandId() == null) throw new IllegalArgumentException("Выберите бренд");
            return variantService.requireModelOfBrand(request.modelId(), request.brandId());
        }
        if (request.newModelCode() == null || request.newModelCode().isBlank()) {
            throw new IllegalArgumentException("Выберите модель или укажите код новой модели");
        }
        if (request.brandId() == null) throw new IllegalArgumentException("Выберите бренд");

        // <--- 1. ИЗВЛЕКАЕМ ФЛАГ СОЛНЦЕЗАЩИТНЫХ (по умолчанию false)
        Boolean isSunglasses = request.newModelSunglasses() != null ? request.newModelSunglasses() : false;

        // <--- 2. ПЕРЕДАЕМ 6 АРГУМЕНТОВ (brandId, code, genderId, materialId, shapeId, sunglasses)
        FrameModel model = variantService.findOrCreateModel(request.brandId(), request.newModelCode(), null, null, null, isSunglasses);

        if (model.isArchived()) throw new IllegalArgumentException("Модель находится в архиве. Выберите другую модель.");
        return model;
    }

    private List<Map<String, Object>> historyRows(Long variantId) {
        return changeRepository.findTop50ByVariantIdOrderByCreatedAtDescIdDesc(variantId).stream()
                .map(change -> Map.<String, Object>of(
                        "id", change.getId(),
                        "createdAt", change.getCreatedAt().toString(),
                        "user", change.getUser().getUsername(),
                        "field", fieldLabel(change.getField()),
                        "fieldCode", change.getField(),
                        "oldValue", String.valueOf(change.getOldValue()),
                        "newValue", String.valueOf(change.getNewValue()),
                        "batchId", String.valueOf(change.getBatchId()),
                        "reason", String.valueOf(change.getReason())))
                .toList();
    }

    private static String fieldLabel(String field) {
        return switch (field == null ? "" : field) {
            case VariantEditService.FIELD_MODEL -> "Модель и бренд";
            case VariantEditService.FIELD_COLORS -> "Цвет и тип отделки";
            case VariantEditService.FIELD_SIZE -> "Размер";
            case VariantEditService.FIELD_ARCHIVED -> "Архив";
            default -> field;
        };
    }

    private Map<String, Object> duplicateRow(Variant duplicate) {
        if (duplicate == null) return Map.of();
        return Map.of("id", duplicate.getId(), "barcode", duplicate.getBarcode(), "label",
                duplicate.getFrameModel().getBrand().getName() + " " + duplicate.getFrameModel().getCode()
                        + " " + duplicate.getColorsLabel() + " " + duplicate.getSizeLens() + "-"
                        + duplicate.getSizeBridge() + "-" + duplicate.getSizeTemple());
    }

    private Variant requireVariant(Long id) {
        return variantRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Вариант не найден"));
    }

    private ResponseEntity<?> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("ok", false, "message", message));
    }

    public record ColorInput(Long colorId, Long finishId) {}

    public record EditRequest(Long brandId, Long modelId, String newModelCode, Boolean newModelSunglasses, List<ColorInput> colors,
                              int sizeLens, int sizeBridge, int sizeTemple, boolean noSize, String reason) {}}
