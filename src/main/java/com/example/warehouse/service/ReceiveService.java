package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import com.example.warehouse.web.dto.ReceiveForm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Handles every write for one receive submission in a single transaction. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReceiveService {
    public static final int MAX_LINE_QTY = 10_000;

    private final BrandRepository brandRepository;
    private final ColorRepository colorRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final LocationRepository locationRepository;
    private final AppUserRepository appUserRepository;
    private final VariantService variantService;
    private final StockService stockService;
    private final AccessoryTypeRepository accessoryTypeRepository;
    private final AccessoryMaterialRepository accessoryMaterialRepository;
    private final MaterialRepository materialRepository; // <--- ДОБАВИТЬ ЭТО

    private Brand resolveBrand(ReceiveForm form) {
        if (hasText(form.getNewBrandName())) {
            String brandName = form.getNewBrandName().trim();
            Brand brand = brandRepository.findByNameIgnoreCase(brandName).orElseGet(() -> {
                Brand created = new Brand();
                created.setName(brandName);
                return brandRepository.save(created);
            });
            if (brand.isArchived()) {
                brand.setArchived(false);
                brand = brandRepository.save(brand);
            }
            return brand;
        }
        Long brandId = requiredId(form.getBrandId(), "Выберите бренд.");
        return brandRepository.findById(brandId)
                .filter(value -> !value.isArchived())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Бренд не найден или архивирован. Обновите страницу и выберите бренд снова."));
    }

    private ReceiveResult receiveAccessory(ReceiveForm form, String username) {
        Brand brand = resolveBrand(form);

        AccessoryType type = accessoryTypeRepository
                .findById(requiredId(form.getAccessoryTypeId(), "Выберите тип аксессуара."))
                .filter(value -> !value.isArchived())
                .orElseThrow(() -> new IllegalArgumentException("Тип аксессуара не найден или архивирован."));

        AccessoryMaterial material = hasText(form.getAccessoryMaterialId())
                ? accessoryMaterialRepository
                .findById(requiredId(form.getAccessoryMaterialId(), "Некорректный материал аксессуара."))
                .filter(value -> !value.isArchived())
                .orElseThrow(() -> new IllegalArgumentException("Материал аксессуара не найден или архивирован."))
                : null;

        List<VariantService.ColorChoice> colors = resolveColors(form);

        Location location = locationRepository
                .findById(requiredId(form.getLocationId(), "Выберите ячейку."))
                .filter(value -> !value.isArchived() && "SHELF".equals(value.getType()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Ячейка не найдена или недоступна. Выберите ячейку снова."));

        AppUser user = appUserRepository.findByUsername(username)
                .filter(AppUser::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Учётная запись недоступна. Обратитесь к администратору."));

        List<String> quantities = form.getLineQty();
        if (quantities == null || quantities.isEmpty()) {
            throw new IllegalArgumentException("Укажите количество.");
        }
        int total = 0;
        for (int i = 0; i < quantities.size(); i++) {
            int qty = requiredInt(at(quantities, i), "Строка " + (i + 1) + ": укажите количество целым числом.");
            if (qty < 1 || qty > MAX_LINE_QTY) {
                throw new IllegalArgumentException("Количество должно быть целым от 1 до " + MAX_LINE_QTY + ".");
            }
            total += qty;
        }

        Variant variant = variantService.findOrCreateAccessory(brand, type, material, colors).variant();

        // === ИСПРАВЛЕНИЕ: считываем ленивые данные ДО вызова stockService,
        // который очищает persistence context (clearAutomatically=true) ===
        String colorsLabel = variant.getColorsLabel();
        String barcode = variant.getBarcode();

        stockService.receiveStock(variant, location, total, user, form.getComment());

        return new ReceiveResult(type.getName(), colorsLabel, barcode,
                location.getCode(), total, 1);
    }

    @Transactional
    public ReceiveResult receive(ReceiveForm form, String username) {
        if (form.isAccessory()) {
            return receiveAccessory(form, username);
        }
        Brand brand = resolveBrand(form);


        FrameModel model;
        if (hasText(form.getExistingModelId())) {
            model = variantService.requireModelOfBrand(requiredId(form.getExistingModelId(), "Выберите модель."), brand.getId());
            if (model.isArchived()) throw new IllegalArgumentException("Модель находится в архиве. Выберите другую модель.");
        } else {
            Long materialId = null;
            if (hasText(form.getNewModelMaterialId())) {
                try {
                    materialId = Long.valueOf(form.getNewModelMaterialId());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Выбран некорректный материал.");
                }
            }
            Boolean isSunglasses = form.getNewModelSunglasses() != null && form.getNewModelSunglasses();

            BigDecimal cost = parseOptionalCost(form.getNewModelCost());
            model = variantService.findOrCreateModel(
                    brand.getId(), form.getNewModelCode(), null, materialId, null, isSunglasses, cost);
            if (model.isArchived()) throw new IllegalArgumentException("Модель находится в архиве. Выберите другую модель.");
        }

        List<VariantService.ColorChoice> colors = resolveColors(form);
        Location location = locationRepository.findById(requiredId(form.getLocationId(), "Выберите ячейку."))
                .filter(value -> !value.isArchived() && "SHELF".equals(value.getType()))
                .orElseThrow(() -> new IllegalArgumentException("Ячейка не найдена или недоступна. Выберите ячейку снова."));
        AppUser user = appUserRepository.findByUsername(username)
                .filter(AppUser::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Учётная запись недоступна. Обратитесь к администратору."));

        List<String> quantities = form.getLineQty();
        if (quantities == null || quantities.isEmpty()) {
            throw new IllegalArgumentException("Добавьте хотя бы одну строку размера и количества.");
        }
        if (quantities.size() > 100) {
            throw new IllegalArgumentException("В одной приёмке можно указать не более 100 строк размера.");
        }

        Set<String> seenSizes = new HashSet<>();
        int total = 0;
        int rows = 0;
        String lastColorsLabel = null;
        String lastBarcode = null;
        for (int i = 0; i < quantities.size(); i++) {
            int line = i + 1;
            boolean noSize = "true".equalsIgnoreCase(at(form.getNoSize(), i));
            int lens = noSize ? 0 : requiredInt(at(form.getSizeLens(), i), "Строка " + line + ": укажите размер линзы или отметьте «Без размера».");
            int bridge = noSize ? 0 : requiredInt(at(form.getSizeBridge(), i), "Строка " + line + ": укажите размер моста или отметьте «Без размера».");
            int temple = noSize ? 0 : requiredInt(at(form.getSizeTemple(), i), "Строка " + line + ": укажите размер дужки или отметьте «Без размера».");
            try {
                variantService.validateSize(lens, bridge, temple);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Строка " + line + ": размеры вне диапазона. Допустимо 30–70 / 10–30 / 100–160 либо отметьте «Без размера».");
            }
            String sizeKey = lens + "-" + bridge + "-" + temple;
            if (!seenSizes.add(sizeKey)) {
                throw new IllegalArgumentException("Строка " + line + ": такой размер уже указан. Удалите повторяющуюся строку.");
            }
            int qty = requiredInt(at(quantities, i), "Строка " + line + ": укажите количество целым числом.");
            if (qty < 1 || qty > MAX_LINE_QTY) {
                throw new IllegalArgumentException("Строка " + line + ": количество должно быть целым от 1 до " + MAX_LINE_QTY + ".");
            }

            Variant variant = variantService.findOrCreate(model, colors, lens, bridge, temple).variant();
            // Capture lazy variant data before StockService's native stock update clears the
            // persistence context (upsertQty uses clearAutomatically=true).
            lastColorsLabel = variant.getColorsLabel();
            lastBarcode = variant.getBarcode();
            // StockService participates in this transaction, so later failures undo this and earlier rows.
            stockService.receiveStock(variant, location, qty, user, form.getComment());
            total += qty;
            rows++;
        }
        return new ReceiveResult(model.getCode(), lastColorsLabel, lastBarcode,
                location.getCode(), total, rows);
    }

    private BigDecimal parseOptionalCost(String rawCost) {
        if (!hasText(rawCost)) {
            return null;
        }
        try {
            return new BigDecimal(rawCost.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Укажите стоимость модели числом, например 1250,00");
        }
    }

    private List<VariantService.ColorChoice> resolveColors(ReceiveForm form) {
        List<String> ids = form.getColorIds();
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Добавьте хотя бы один цвет.");
        ColorFinish defaultFinish = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue()
                .orElseThrow(() -> new IllegalArgumentException("Не настроен активный тип цвета по умолчанию."));
        List<VariantService.ColorChoice> choices = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            final int index = i;
            String rawId = at(ids, i);
            Color color;
            if (hasText(rawId)) {
                color = colorRepository.findById(requiredId(rawId, "Выберите цвет."))
                        .filter(value -> !value.isArchived())
                        .orElseThrow(() -> new IllegalArgumentException("Цвет не найден или отключён. Выберите цвет снова."));
            } else {
                String name = at(form.getColorNames(), i);
                String code = at(form.getColorCodes(), i);
                if (!hasText(name) || !hasText(code)) throw new IllegalArgumentException("Для нового цвета укажите название и код.");
                String normalizedName = name.trim();
                String normalizedCode = code.trim().toUpperCase(java.util.Locale.ROOT);
                color = colorRepository.findByName(normalizedName).orElse(null);
                if (color == null) color = colorRepository.findByCode(normalizedCode).orElse(null);
                if (color != null && color.isArchived()) {
                    throw new IllegalArgumentException("Цвет с таким названием или кодом находится в архиве. Выберите другой цвет или восстановите его в справочнике.");
                }
                if (color == null) {
                    Color created = new Color();
                    created.setName(normalizedName);
                    created.setCode(normalizedCode);
                    String hex = at(form.getColorHexes(), index);
                    if (hex == null || !hex.matches("^#[0-9A-Fa-f]{6}$")) {
                        throw new IllegalArgumentException("Для нового цвета укажите цвет в формате #RRGGBB.");
                    }
                    created.setHex(hex);
                    String group = at(form.getColorGroups(), index);
                    try {
                        created.setColorGroup(group == null ? ColorGroup.REGULAR : ColorGroup.valueOf(group));
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("Выберите группу нового цвета.");
                    }
                    color = colorRepository.save(created);
                }
            }
            String rawFinish = at(form.getFinishIds(), i);
            ColorFinish finish = hasText(rawFinish)
                    ? colorFinishRepository.findById(requiredId(rawFinish, "Выберите тип цвета."))
                        .filter(ColorFinish::isActive)
                        .orElseThrow(() -> new IllegalArgumentException("Тип цвета не найден или отключён. Выберите тип снова."))
                    : defaultFinish;
            choices.add(new VariantService.ColorChoice(color, finish, i));
        }
        VariantService.canonicalColorsKey(choices); // Also rejects duplicate color + finish pairs.
        return choices;
    }

    private static String at(List<String> values, int index) {
        return values != null && index < values.size() ? values.get(index) : null;
    }

    private static boolean hasText(String value) { return value != null && !value.isBlank(); }

    private static Long requiredId(String value, String message) {
        if (!hasText(value)) throw new IllegalArgumentException(message);
        try { return Long.valueOf(value); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(message); }
    }

    private static int requiredInt(String value, String message) {
        if (!hasText(value)) throw new IllegalArgumentException(message);
        try { return Integer.parseInt(value); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(message); }
    }

    public record ReceiveResult(String modelCode, String colorsLabel, String barcode,
                                String locationCode, int quantity, int rows) { }
}
