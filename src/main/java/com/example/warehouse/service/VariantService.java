package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.ColorRepository;
import com.example.warehouse.catalog.repository.ColorFinishRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import com.example.warehouse.catalog.repository.GenderRepository;
import com.example.warehouse.catalog.repository.MaterialRepository;
import com.example.warehouse.catalog.repository.ShapeRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
import com.example.warehouse.catalog.repository.VariantColorRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Единственное место, где создаются и находятся варианты (модель + цвет + размер).
 *
 * Эту логику используют и приёмка (StockController.processReceive), и окно
 * «+ Новый вариант» в справочниках (DictionaryApiController). Дублировать её нельзя:
 * штрихкод берётся из sequence только здесь, проверка дубля — тоже.
 *
 * Создание варианта НЕ создаёт остаток и НЕ создаёт операций: только карточку
 * и штрихкод. Остаток меняет StockService (AGENTS.md).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VariantService {

    /**
     * Допустимые размеры оправы. Приёмка умеет принимать «мульти-размер» — там размеры
     * не указываются и приходят нулями, поэтому (0, 0, 0) — тоже допустимый размер.
     * Это удерживает существующее поведение приёмки и отсекает явный мусор
     * (например, дужку 1000 мм) в окне создания варианта.
     */
    public static final int MIN_LENS = 30, MAX_LENS = 70;
    public static final int MIN_BRIDGE = 10, MAX_BRIDGE = 30;
    public static final int MIN_TEMPLE = 100, MAX_TEMPLE = 160;

    private final VariantRepository variantRepository;
    private final FrameModelRepository frameModelRepository;
    private final BrandRepository brandRepository;
    private final ColorRepository colorRepository;
    private final ColorFinishRepository colorFinishRepository;
    private final VariantColorRepository variantColorRepository;
    private final GenderRepository genderRepository;
    private final MaterialRepository materialRepository;
    private final ShapeRepository shapeRepository;

    /**
     * Аксессуар: бренд + тип + составной цвет (без размеров и отделки в подписи).
     * Штрихкод берётся из отдельной последовательности 4xxxxxxx.
     * Дубль «бренд + тип + цвета» не создаётся: находится существующий,
     * архивный — возвращается из архива (то же правило, что у оправ).
     */
    @Transactional
    public CreateResult findOrCreateAccessory(Brand brand, AccessoryType type, AccessoryMaterial material,
                                              List<ColorChoice> choices) {
        if (brand == null) throw new IllegalArgumentException("Выберите бренд");
        if (type == null) throw new IllegalArgumentException("Выберите тип аксессуара");
        String key = canonicalColorsKey(choices);

        Variant existing = variantRepository
                .findByBrand_IdAndAccessoryType_IdAndColorsKey(brand.getId(), type.getId(), key)
                .orElse(null);
        if (existing != null) {
            if (existing.isArchived()) {
                existing.setArchived(false);
                variantRepository.save(existing);
                log.info("Аксессуар {} возвращён из архива", existing.getBarcode());
                return new CreateResult(existing, Outcome.RESTORED);
            }
            return new CreateResult(existing, Outcome.EXISTS);
        }

        Variant variant = new Variant();
        variant.setAccessory(true);
        variant.setBrand(brand);
        variant.setAccessoryType(type);
        variant.setAccessoryMaterial(material);
        variant.setColor(choices.get(0).color());
        variant.setColorsKey(key);
        // У аксессуаров размера нет: храним нули, как «мульти-размер» у оправ
        variant.setSizeLens(0);
        variant.setSizeBridge(0);
        variant.setSizeTemple(0);
        for (ColorChoice choice : choices) {
            VariantColor vc = new VariantColor();
            vc.setColor(choice.color());
            vc.setFinish(choice.finish());
            vc.setPosition(choice.position());
            variant.addVariantColor(vc);
        }
        variant.setBarcode(String.valueOf(variantRepository.getNextAccessoryBarcodeSeq()));
        variant = variantRepository.save(variant);
        log.info("Создан аксессуар: штрихкод {} ({} {}, цвета: {})",
                variant.getBarcode(), brand.getName(), type.getName(), variant.getColorsLabel());
        return new CreateResult(variant, Outcome.CREATED);
    }

    /** Что делать, если вариант уже есть в базе. */
    public enum Outcome {
        /** Вариант создан впервые. */
        CREATED,
        /** Вариант уже был — второй не создаём. */
        EXISTS,
        /** Вариант был в архиве — вернули из архива вместо создания второго. */
        RESTORED
    }

    /** Результат создания: сам вариант, что произошло и «человеческое» сообщение. */
    public record CreateResult(Variant variant, Outcome outcome) {
        public boolean created() {
            return outcome == Outcome.CREATED;
        }
    }

    /** Данные для создания одного варианта: модель, цвет и размер. */
    public record CreateRequest(FrameModel model, Color color, int sizeLens, int sizeBridge, int sizeTemple) {
    }

    public record ColorChoice(Color color, ColorFinish finish, int position) { }

    /**
     * Находит вариант (модель + цвет + размер) или создаёт новый.
     *
     * Если вариант есть в архиве — он возвращается из архива, а не создаётся второй:
     * правило «физически не удаляем, архивируем» иначе дало бы варианты-двойники с разными кодами.
     */
    @Transactional
    public CreateResult findOrCreate(CreateRequest request) {
        ColorFinish defaultFinish = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue()
                .orElseThrow(() -> new IllegalStateException("Не настроен тип цвета по умолчанию"));
        return findOrCreate(request.model(), List.of(new ColorChoice(request.color(), defaultFinish, 0)),
                request.sizeLens(), request.sizeBridge(), request.sizeTemple());
    }

    @Transactional
    public CreateResult findOrCreate(FrameModel model, List<ColorChoice> choices,
                                    int sizeLens, int sizeBridge, int sizeTemple) {
        validateSize(sizeLens, sizeBridge, sizeTemple);
        String key = canonicalColorsKey(choices);
        Variant existing = variantRepository.findByFrameModelAndColorsKeyAndSizeLensAndSizeBridgeAndSizeTemple(
                model, key, sizeLens, sizeBridge, sizeTemple).orElse(null);

        if (existing != null) {
            if (existing.isArchived()) {
                existing.setArchived(false);
                variantRepository.save(existing);
                log.info("Вариант {} возвращён из архива", existing.getBarcode());
                return new CreateResult(existing, Outcome.RESTORED);
            }
            return new CreateResult(existing, Outcome.EXISTS);
        }

        Variant variant = new Variant();
        variant.setFrameModel(model);
        variant.setColor(choices.get(0).color());
        variant.setColorsKey(key);
        variant.setSizeLens(sizeLens);
        variant.setSizeBridge(sizeBridge);
        variant.setSizeTemple(sizeTemple);
        for (ColorChoice choice : choices) {
            VariantColor vc = new VariantColor();
            vc.setColor(choice.color());
            vc.setFinish(choice.finish());
            vc.setPosition(choice.position());
            variant.addVariantColor(vc);
        }
        variant.setBarcode(nextBarcode());
        variant = variantRepository.save(variant);
        log.info("Создан вариант: штрихкод {} для модели {}", variant.getBarcode(), model.getCode());
        return new CreateResult(variant, Outcome.CREATED);
    }

    public static String canonicalColorsKey(List<ColorChoice> choices) {
        if (choices == null || choices.isEmpty()) throw new IllegalArgumentException("Добавьте хотя бы один цвет");
        List<ColorChoice> sorted = choices.stream().sorted(java.util.Comparator
                .comparing((ColorChoice choice) -> choice.color() == null ? Long.MAX_VALUE : choice.color().getId())
                .thenComparing(choice -> choice.finish() == null ? Long.MAX_VALUE : choice.finish().getId())).toList();
        List<String> pairs = sorted.stream().map(choice -> {
            if (choice.color() == null || choice.color().getId() == null
                    || choice.finish() == null || choice.finish().getId() == null) {
                throw new IllegalArgumentException("Не найден цвет или тип цвета");
            }
            return choice.color().getId() + ":" + choice.finish().getId();
        }).toList();
        if (pairs.stream().distinct().count() != pairs.size()) {
            throw new IllegalArgumentException("Одинаковая пара цвета и типа указана дважды");
        }
        return String.join(",", pairs);
    }

    /** Создаёт сразу несколько размеров одной модели и цвета. Порядок сохраняется. */
    @Transactional
    public List<CreateResult> findOrCreateAll(FrameModel model, Color color,
                                              List<int[]> sizes) {
        List<CreateResult> results = new ArrayList<>();
        for (int[] size : sizes) {
            results.add(findOrCreate(new CreateRequest(model, color, size[0], size[1], size[2])));
        }
        return results;
    }

    /**
     * Модель по коду в рамках бренда: существующая или новая (с необязательными
     * полом, материалом и формой). Дубликат «бренд + код» не создаётся.
     */
    @Transactional
    public FrameModel findOrCreateModel(Long brandId, String rawCode,
                                        Long genderId, Long materialId, Long shapeId, Boolean sunglasses) {
        return findOrCreateModel(brandId, rawCode, genderId, materialId, shapeId, sunglasses, null);
    }

    @Transactional
    public FrameModel findOrCreateModel(Long brandId, String rawCode,
                                        Long genderId, Long materialId, Long shapeId, Boolean sunglasses,
                                        BigDecimal cost) {
        if (brandId == null) {
            throw new IllegalArgumentException("Выберите бренд");
        }
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase();
        if (code.isEmpty()) {
            throw new IllegalArgumentException("Укажите код модели");
        }

        FrameModel existing = frameModelRepository.findByBrandIdAndCode(brandId, code).orElse(null);
        if (existing != null) {
            log.warn("DEBUG VariantService: Модель уже существует (id={}), возвращаем её без обновления материала!", existing.getId());

            return existing;
        }

        Brand brand = brandRepository.findById(brandId)
                .orElseThrow(() -> new IllegalArgumentException("Бренд не найден"));
        FrameModel model = new FrameModel();
        model.setBrand(brand);
        model.setCode(code);
        if (genderId != null) {
            model.setGender(genderRepository.findById(genderId).orElse(null));
        }
        if (materialId != null) {
            Material mat = materialRepository.findById(materialId).orElse(null);
            log.info("DEBUG VariantService: Материал найден в БД? {}", mat != null);
            model.setMaterial(mat);
        }
        if (shapeId != null) {
            model.setShape(shapeRepository.findById(shapeId).orElse(null));
        }
        if (sunglasses != null) {
            model.setSunglasses(sunglasses); // <--- ДОБАВИТЬ ЭТО
        }
        model.setCost(validateCost(cost));
        model = frameModelRepository.save(model);
        log.info("Создана модель {} для бренда {}", model.getCode(), brand.getName());
        return model;
    }

    /**
     * Модель по id с проверкой, что она относится к выбранному бренду.
     * Используется приёмкой: раньше проверка жила в контроллере, сообщение
     * об ошибке сохранено дословно, чтобы поведение не изменилось.
     */
    @Transactional(readOnly = true)
    public FrameModel requireModelOfBrand(Long modelId, Long brandId) {
        FrameModel model = frameModelRepository.findById(modelId)
                .orElseThrow(() -> new IllegalArgumentException("Модель не найдена"));
        if (brandId != null && !model.getBrand().getId().equals(brandId)) {
            throw new IllegalArgumentException("Модель не принадлежит выбранному бренду");
        }
        return model;
    }

    /**
     * Создание или изменение модели в разделе «Модели» (окно на странице справочников).
     *
     * Код модели уникален в рамках бренда (V7): дубль «бренд + код» не создаётся,
     * вместо этого показывается понятная ошибка. Пол, материал и форма необязательны.
     */
    @Transactional
    public FrameModel saveModel(Long brandId, Long modelId, String rawCode,
                                Long genderId, Long materialId, Long shapeId) {
        return saveModel(brandId, modelId, rawCode, genderId, materialId, shapeId, null, null);
    }

    @Transactional
    public FrameModel saveModel(Long brandId, Long modelId, String rawCode,
                                Long genderId, Long materialId, Long shapeId, Boolean sunglasses) {
        return saveModel(brandId, modelId, rawCode, genderId, materialId, shapeId, sunglasses, null);
    }

    @Transactional
    public FrameModel saveModel(Long brandId, Long modelId, String rawCode,
                                Long genderId, Long materialId, Long shapeId, Boolean sunglasses,
                                BigDecimal cost) {
        if (brandId == null) {
            throw new IllegalArgumentException("Выберите бренд");
        }
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase();
        if (code.isEmpty()) {
            throw new IllegalArgumentException("Укажите код модели");
        }
        if (code.length() > 20) {
            throw new IllegalArgumentException("Код модели длиннее 20 символов — сократите его");
        }

        FrameModel model;
        if (modelId != null) {
            model = frameModelRepository.findById(modelId)
                    .orElseThrow(() -> new IllegalArgumentException("Модель не найдена"));
            if (!model.getBrand().getId().equals(brandId)) {
                throw new IllegalArgumentException("Модель относится к другому бренду");
            }
        } else {
            model = new FrameModel();
            model.setBrand(brandRepository.findById(brandId)
                    .orElseThrow(() -> new IllegalArgumentException("Бренд не найден")));
        }

        frameModelRepository.findByBrandIdAndCode(brandId, code).ifPresent(other -> {
            if (modelId == null || !other.getId().equals(modelId)) {
                throw new IllegalArgumentException(
                        "Модель с кодом " + code + " уже есть у бренда " + model.getBrand().getName());
            }
        });

        model.setCode(code);
        model.setGender(genderId != null ? genderRepository.findById(genderId).orElse(null) : null);
        model.setMaterial(materialId != null ? materialRepository.findById(materialId).orElse(null) : null);

        model.setShape(shapeId != null ? shapeRepository.findById(shapeId).orElse(null) : null);
        if (sunglasses != null) {
            model.setSunglasses(sunglasses); // <--- ДОБАВИТЬ ЭТО
        }
        model.setCost(validateCost(cost));
        FrameModel saved = frameModelRepository.save(model);
        log.info("Модель {} сохранена (бренд {})", saved.getCode(), saved.getBrand().getName());
        return saved;
    }

    private BigDecimal validateCost(BigDecimal cost) {
        if (cost == null) {
            return null;
        }
        if (cost.signum() < 0) {
            throw new IllegalArgumentException("Стоимость модели не может быть отрицательной");
        }
        if (cost.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Укажите стоимость с точностью не более двух знаков после запятой");
        }
        if (cost.precision() - cost.scale() > 10) {
            throw new IllegalArgumentException("Стоимость модели слишком велика");
        }
        return cost.setScale(2);
    }

    /**
     * Архивация модели. Правило AGENTS.md: нельзя архивировать то, чем пользуются —
     * модель с активными вариантами сначала нужно освободить от них.
     */
    @Transactional
    public FrameModel archiveModel(Long modelId) {
        FrameModel model = frameModelRepository.findById(modelId)
                .orElseThrow(() -> new IllegalArgumentException("Модель не найдена"));
        long activeVariants = variantRepository.countByFrameModel_IdAndArchivedFalse(modelId);
        if (activeVariants > 0) {
            throw new IllegalArgumentException("Нельзя архивировать модель " + model.getCode()
                    + ": у неё есть активные варианты (" + activeVariants + "). "
                    + "Сначала перенесите их в архив.");
        }
        model.setArchived(true);
        FrameModel saved = frameModelRepository.save(model);
        log.info("Модель {} перенесена в архив (id {})", saved.getCode(), modelId);
        return saved;
    }

    /** Возврат модели из архива: не должен создавать второй модели с тем же кодом у бренда. */
    @Transactional
    public FrameModel restoreModel(Long modelId) {
        FrameModel model = frameModelRepository.findById(modelId)
                .orElseThrow(() -> new IllegalArgumentException("Модель не найдена"));
        frameModelRepository.findByBrandIdAndCode(model.getBrand().getId(), model.getCode())
                .ifPresent(other -> {
                    if (!other.getId().equals(modelId) && !other.isArchived()) {
                        throw new IllegalArgumentException("Нельзя вернуть из архива: у бренда "
                                + model.getBrand().getName() + " уже есть активная модель "
                                + model.getCode());
                    }
                });
        model.setArchived(false);
        FrameModel saved = frameModelRepository.save(model);
        log.info("Модель {} возвращена из архива (id {})", saved.getCode(), modelId);
        return saved;
    }

    /**
     * Цвет: существующий по id, иначе существующий по названию, иначе новый.
     * Поведение совпадает с приёмкой: код берётся из отдельного поля или из названия.
     */
    @Transactional
    public Color findOrCreateColor(Long existingColorId, String newColorName, String newColorCode) {
        if (existingColorId != null) {
            return colorRepository.findById(existingColorId)
                    .orElseThrow(() -> new IllegalArgumentException("Цвет не найден"));
        }
        String name = newColorName == null ? "" : newColorName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Выберите цвет или укажите название нового");
        }
        String code = (newColorCode != null && !newColorCode.isBlank())
                ? newColorCode.trim().toUpperCase()
                : name.toUpperCase();
        return colorRepository.findByName(name).orElseGet(() -> {
            Color color = new Color();
            color.setName(name);
            color.setCode(code);
            return colorRepository.save(color);
        });
    }

    /**
     * Проверка размера. Ноль означает «не указано» и допустим в любом поле:
     * приёмка принимает и «мульти-размер» (0-0-0), и частично заполненный размер,
     * поэтому её поведение здесь не меняется. Ненулевые значения обязаны попадать
     * в разумные пределы — это отсекает явный мусор (дужка 1000 мм).
     * Ошибка — понятный текст для человека, без технических деталей.
     */
    public static void validateSize(int lens, int bridge, int temple) {
        if (lens != 0 && (lens < MIN_LENS || lens > MAX_LENS)) {
            throw new IllegalArgumentException(
                    "Ширина линзы должна быть от " + MIN_LENS + " до " + MAX_LENS + " мм (например, 52)");
        }
        if (bridge != 0 && (bridge < MIN_BRIDGE || bridge > MAX_BRIDGE)) {
            throw new IllegalArgumentException(
                    "Мост должен быть от " + MIN_BRIDGE + " до " + MAX_BRIDGE + " мм (например, 18)");
        }
        if (temple != 0 && (temple < MIN_TEMPLE || temple > MAX_TEMPLE)) {
            throw new IllegalArgumentException(
                    "Дужка должна быть от " + MIN_TEMPLE + " до " + MAX_TEMPLE + " мм (например, 140)");
        }
    }

    /** Штрихкод нового варианта из последовательности БД (1xxxxxxx). */
    private String nextBarcode() {
        return String.valueOf(variantRepository.getNextVariantBarcodeSeq());
    }
}
