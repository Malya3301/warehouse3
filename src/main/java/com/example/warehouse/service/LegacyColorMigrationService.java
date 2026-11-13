package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class LegacyColorMigrationService {

    private final VariantRepository variantRepository;
    private final ColorRepository colorRepository;
    private final ColorFinishRepository colorFinishRepository;

    private static final List<String> KNOWN_FINISHES = List.of(
            "прозрачный", "глянцевый", "матовый", "металлический", "металлик", "хамелеон"
    );

    private static final Map<String, String> FINISH_NORMALIZATION = Map.of(
            "прозрачным", "прозрачный",
            "матовым", "матовый",
            "глянцевым", "глянцевый",
            "металлическим", "металлический",
            "металликом", "металлик",
            "хамелеоном", "хамелеон"
    );

    private static final Pattern FINISH_PATTERN = Pattern.compile(
            "(.+?)\\s+(" + String.join("|", KNOWN_FINISHES) + ")$",
            Pattern.CASE_INSENSITIVE
    );

    @Transactional
    public void migrateLegacyColors() {
        ColorFinish defaultFinish = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue()
                .orElseThrow(() -> new IllegalStateException("Не настроен тип цвета по умолчанию."));

        log.info("=== НАЧАЛО МИГРАЦИИ ===");
        log.info("Default finish: id={}, name='{}'", defaultFinish.getId(), defaultFinish.getName());

        List<Color> legacyColors = colorRepository.findAll().stream()
                .filter(c -> c.getName() != null && !c.isArchived())
                .filter(c -> c.getName().contains(",") ||
                        c.getName().toLowerCase().contains(" с ") ||
                        FINISH_PATTERN.matcher(c.getName()).find())
                .toList();

        log.info("Найдено {} потенциально устаревших записей цветов для миграции.", legacyColors.size());

        for (Color legacyColor : legacyColors) {
            log.info("\n=== Обработка цвета: id={}, name='{}', code='{}' ===",
                    legacyColor.getId(), legacyColor.getName(), legacyColor.getCode());

            List<Variant> variants = variantRepository.findByColor(legacyColor);
            log.info("  Найдено {} вариантов с этим цветом.", variants.size());

            for (Variant variant : variants) {
                log.info("  --- Обработка варианта id={}, barcode={} ---", variant.getId(), variant.getBarcode());

                String[] parts = legacyColor.getName().split(",");
                List<VariantService.ColorChoice> newChoices = new ArrayList<>();
                int position = 0;

                for (String part : parts) {
                    String trimmed = part.trim();
                    log.info("    [Парсинг] Входная строка: '{}'", trimmed);

                    ParsedColor parsed = parseColorAndFinish(trimmed, defaultFinish.getName());
                    log.info("    [Парсинг] Результат: colorName='{}', finishName='{}', isTransparent={}",
                            parsed.colorName(), parsed.finishName(), parsed.isTransparent());

                    if (parsed.colorName() == null || parsed.colorName().isBlank()) {
                        log.error("    [ОШИБКА] Не удалось распознать имя цвета в '{}'. Пропускаем часть.", trimmed);
                        continue;
                    }

                    Color newColor = findOrCreateColor(parsed.colorName(), legacyColor.getCode(), parsed.isTransparent());
                    log.info("    [Цвет] Обработан: id={}, name='{}', code='{}'", newColor.getId(), newColor.getName(), newColor.getCode());

                    ColorFinish finish = colorFinishRepository.findByNameIgnoreCase(parsed.finishName())
                            .orElse(defaultFinish);
                    log.info("    [Финиш] Обработан: id={}, name='{}'", finish.getId(), finish.getName());

                    newChoices.add(new VariantService.ColorChoice(newColor, finish, position++));
                }

                if (newChoices.isEmpty()) {
                    log.error("  [ПРОПУСК] Не удалось создать ни одного цвета для варианта {}. Пропускаем.", variant.getId());
                    continue;
                }

                String newColorsKey = VariantService.canonicalColorsKey(newChoices);
                log.info("    [Ключ] Новый colors_key: '{}'", newColorsKey);

                // === ПРОВЕРКА НА ДУБЛИКАТЫ ===
                boolean isDuplicate = variantRepository.existsByFrameModelAndColorsKeyAndSizeLensAndSizeBridgeAndSizeTemple(
                        variant.getFrameModel(), newColorsKey, variant.getSizeLens(), variant.getSizeBridge(), variant.getSizeTemple()
                );

                if (isDuplicate) {
                    log.warn("    [ДУБЛИКАТ] Вариант {} дублирует уже мигрированный вариант (та же модель, размер и colors_key='{}').", variant.getId(), newColorsKey);
                    log.info("    [ДЕЙСТВИЕ] Перенаправляем variant.color на новый базовый цвет, но НЕ меняем colors_key, чтобы избежать нарушения уникальности (uq_variants_model_size_colors).");

                    // Берем первый распарсенный цвет как основной (например, "Чёрный")
                    Color baseColor = newChoices.get(0).color();
                    variant.setColor(baseColor);

                    // ВАЖНО: Не очищаем variantColors и не меняем colors_key, иначе будет ошибка уникального ключа
                    variantRepository.save(variant);
                    continue;
                }

                // === ОБЫЧНОЕ СОХРАНЕНИЕ (если не дубликат) ===
                log.info("    [СОХРАНЕНИЕ] Обновляем variantColors и colors_key...");
                variant.getVariantColors().clear();
                for (VariantService.ColorChoice choice : newChoices) {
                    VariantColor vc = new VariantColor();
                    vc.setVariant(variant);
                    vc.setColor(choice.color());
                    vc.setFinish(choice.finish());
                    vc.setPosition(choice.position());
                    variant.getVariantColors().add(vc);
                }

                variant.setColorsKey(newColorsKey);
                variantRepository.save(variant);
                log.info("  ✓ Вариант {} успешно мигрирован.", variant.getId());
            }

            legacyColor.setArchived(true);
            colorRepository.save(legacyColor);
            log.info("Старый цвет '{}' архивирован.\n", legacyColor.getName());
        }
        log.info("=== МИГРАЦИЯ УСПЕШНО ЗАВЕРШЕНА ===");
    }

    private ParsedColor parseColorAndFinish(String text, String defaultFinishName) {
        text = text.trim();

        // Сценарий 1: "серый с прозрачным"
        int sIndex = text.toLowerCase().indexOf(" с ");
        if (sIndex > 0) {
            String colorPart = text.substring(0, sIndex).trim();
            String finishPart = text.substring(sIndex + 3).trim();

            String normalizedFinish = FINISH_NORMALIZATION.getOrDefault(
                    finishPart.toLowerCase(), finishPart);

            return new ParsedColor(
                    capitalize(colorPart),
                    capitalize(normalizedFinish),
                    normalizedFinish.equalsIgnoreCase("прозрачный")
            );
        }

        // Сценарий 2: "серый прозрачный" (регулярное выражение)
        Matcher matcher = FINISH_PATTERN.matcher(text);
        if (matcher.find()) {
            String colorPart = matcher.group(1).trim();
            String finishPart = matcher.group(2).trim().toLowerCase();

            return new ParsedColor(
                    capitalize(colorPart),
                    capitalize(finishPart),
                    finishPart.equalsIgnoreCase("прозрачный")
            );
        }

        // Сценарий 3: Просто цвет (без явного указания отделки)
        return new ParsedColor(capitalize(text), defaultFinishName, false);
    }

    private Color findOrCreateColor(String colorName, String legacyCodePrefix, boolean isTransparent) {
        Color existing = colorRepository.findAll().stream()
                .filter(c -> c.getName().equalsIgnoreCase(colorName))
                .findFirst()
                .orElse(null);

        if (existing != null) {
            return existing;
        }

        Color newColor = new Color();
        newColor.setName(colorName);

        String baseCode = (legacyCodePrefix != null && !legacyCodePrefix.isBlank())
                ? legacyCodePrefix.split("-")[0].toUpperCase()
                : colorName.substring(0, Math.min(3, colorName.length())).toUpperCase();

        String uniqueSuffix = String.valueOf((int)(Math.random() * 10000));
        String newCode = baseCode + "-" + uniqueSuffix;

        while (colorRepository.findByCode(newCode).isPresent()) {
            uniqueSuffix = String.valueOf((int)(Math.random() * 10000));
            newCode = baseCode + "-" + uniqueSuffix;
        }

        newColor.setCode(newCode);
        newColor.setColorGroup(isTransparent ? ColorGroup.TRANSPARENT : ColorGroup.REGULAR);
        newColor.setHex("#808080");

        return colorRepository.save(newColor);
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1).toLowerCase();
    }

    private record ParsedColor(String colorName, String finishName, boolean isTransparent) {}
}